package server.logic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import common.ErrorCode;
import common.ProtocolConstants;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Xác thực và phân quyền cho Hub:
 * - Lưu tài khoản bền vững ra file JSON (data/users.json), không mất khi khởi động lại Hub.
 * - Mật khẩu được băm PBKDF2WithHmacSHA256 kèm salt ngẫu nhiên (không lưu dạng rõ).
 * - Hỗ trợ mật khẩu đã băm SHA-256 từ Client (tiền tố "sha256:") để không truyền dạng rõ qua mạng.
 * - Phân quyền theo vai trò: ADMIN (toàn quyền), USER (điều khiển các phòng được cấp phép),
 *   GUEST (chỉ được xem trạng thái QUERY).
 *
 * @author Họ tên: Khương Hồng Anh
 *         MSSV: 2380600044
 *         Lớp: 23DTHE5
 */
public class AuthService {

    /** Mã bí mật thiết bị phải gửi kèm khi REGISTER (có thể đổi nếu muốn). */
    public static final String DEVICE_SECRET = "smarthome2026";

    /** Tiền tố đánh dấu mật khẩu đã được băm SHA-256 ở phía Client. */
    public static final String CLIENT_HASH_PREFIX = "sha256:";

    private static final String DEFAULT_USERS_FILE = "data/users.json";
    private static final int PBKDF2_ITERATIONS = 10000;
    private static final int PBKDF2_KEY_LENGTH = 256;
    private static final int SALT_BYTES = 16;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type USERS_MAP_TYPE = new TypeToken<LinkedHashMap<String, UserAccount>>() { }.getType();
    private static final SecureRandom RANDOM = new SecureRandom();

    public enum Role {
        ADMIN,
        USER,
        GUEST
    }

    /** Thông tin một tài khoản được lưu trong file JSON. */
    public static final class UserAccount {
        private String username;
        private String passwordHash; // định dạng: saltBase64:hashBase64
        private Role role;
        private Set<String> allowedRooms;       // rỗng với ADMIN nghĩa là mọi phòng
        private Set<String> allowedDeviceTypes; // light / fan / ac; null với JSON cũ = mọi loại

        public UserAccount() {
        }

        public UserAccount(String username, String passwordHash, Role role, Set<String> allowedRooms) {
            this(username, passwordHash, role, allowedRooms, null);
        }

        public UserAccount(String username, String passwordHash, Role role,
                Set<String> allowedRooms, Set<String> allowedDeviceTypes) {
            this.username = username;
            this.passwordHash = passwordHash;
            this.role = role;
            this.allowedRooms = allowedRooms != null ? new HashSet<>(allowedRooms) : new HashSet<>();
            this.allowedDeviceTypes = allowedDeviceTypes != null
                    ? new HashSet<>(allowedDeviceTypes) : null;
        }

        public UserAccount copy() {
            Set<String> typesCopy = allowedDeviceTypes != null ? new HashSet<>(allowedDeviceTypes) : null;
            return new UserAccount(username, passwordHash, getRole(), allowedRooms, typesCopy);
        }

        public String getUsername() { return username; }
        public String getPasswordHash() { return passwordHash; }
        public Role getRole() { return role != null ? role : Role.GUEST; }
        public Set<String> getAllowedRooms() {
            return allowedRooms != null ? allowedRooms : Collections.emptySet();
        }
        /** Trả về null nếu file JSON cũ chưa khai báo trường này (hiểu là mọi loại thiết bị). */
        public Set<String> getAllowedDeviceTypes() {
            return allowedDeviceTypes;
        }
    }

    /** Kết quả kiểm tra quyền điều khiển. */
    public static final class AuthDecision {
        private final boolean allowed;
        private final String errorCode;
        private final String reason;

        private AuthDecision(boolean allowed, String errorCode, String reason) {
            this.allowed = allowed;
            this.errorCode = errorCode;
            this.reason = reason;
        }

        public static AuthDecision allow() {
            return new AuthDecision(true, null, null);
        }

        public static AuthDecision deny(String errorCode, String reason) {
            return new AuthDecision(false, errorCode, reason);
        }

        public boolean isAllowed() { return allowed; }
        public String getErrorCode() { return errorCode; }
        public String getReason() { return reason; }
    }

    private final Path storagePath;
    private final Map<String, UserAccount> users = new ConcurrentHashMap<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    private void fireChanged() {
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (RuntimeException ex) {
                // listener lỗi không được làm hỏng luồng xử lý xác thực
            }
        }
    }

    public AuthService() {
        this(Paths.get(DEFAULT_USERS_FILE));
    }

    public AuthService(Path storagePath) {
        this.storagePath = storagePath;
        loadOrSeed();
    }

    // ================= Đăng nhập / Đăng ký =================

    /** Kiểm tra tên đăng nhập và mật khẩu (nhận cả mật khẩu gốc hoặc chuỗi "sha256:<hex>"). */
    public boolean checkLogin(String user, String passwordOrDigest) {
        if (user == null || passwordOrDigest == null) {
            return false;
        }
        UserAccount acc = users.get(user.trim());
        if (acc == null || acc.getPasswordHash() == null) {
            return false;
        }
        String normalized = normalizeTransportPassword(passwordOrDigest);
        return verifyPassword(normalized, acc.getPasswordHash());
    }

    /** Đúng mã bí mật của thiết bị. */
    public boolean checkDeviceSecret(String secret) {
        if (secret == null) {
            return false;
        }
        return MessageDigest.isEqual(
                DEVICE_SECRET.getBytes(StandardCharsets.UTF_8),
                secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Tạo tài khoản mới (mặc định vai trò GUEST: chỉ xem trạng thái QUERY, an toàn hơn).
     * Trả về false nếu tên đã tồn tại, rỗng, có khoảng trắng hoặc mật khẩu quá ngắn.
     */
    public boolean registerUser(String user, String passwordOrDigest) {
        return registerUser(user, passwordOrDigest, Role.GUEST, Collections.emptySet());
    }

    /** Tạo tài khoản với vai trò và danh sách phòng cụ thể, rồi lưu ngay xuống file JSON. */
    public synchronized boolean registerUser(String user, String passwordOrDigest,
            Role role, Set<String> allowedRooms) {
        return registerUser(user, passwordOrDigest, role, allowedRooms, null);
    }

    /** Tạo tài khoản với vai trò, phòng và loại thiết bị cụ thể, rồi lưu ngay xuống file JSON. */
    public synchronized boolean registerUser(String user, String passwordOrDigest,
            Role role, Set<String> allowedRooms, Set<String> allowedDeviceTypes) {
        if (user == null || passwordOrDigest == null) {
            return false;
        }
        user = user.trim();
        if (user.isEmpty() || user.contains(" ")) {
            return false;
        }
        if (!passwordOrDigest.startsWith(CLIENT_HASH_PREFIX) && passwordOrDigest.length() < 4) {
            return false;
        }
        if (users.containsKey(user)) {
            return false;
        }
        String normalized = normalizeTransportPassword(passwordOrDigest);
        String storedHash = hashPassword(normalized);
        UserAccount acc = new UserAccount(user, storedHash,
                role != null ? role : Role.GUEST, allowedRooms, allowedDeviceTypes);
        users.put(user, acc);
        save();
        fireChanged();
        return true;
    }

    /** Cập nhật vai trò, phòng và loại thiết bị được phép điều khiển cho một tài khoản. */
    public synchronized boolean updatePermissions(String username, Role role,
            Set<String> allowedRooms, Set<String> allowedDeviceTypes) {
        if (username == null) {
            return false;
        }
        UserAccount existing = users.get(username.trim());
        if (existing == null) {
            return false;
        }
        UserAccount updated = new UserAccount(
                existing.getUsername(),
                existing.getPasswordHash(),
                role != null ? role : Role.GUEST,
                allowedRooms != null ? allowedRooms : Collections.emptySet(),
                allowedDeviceTypes != null ? allowedDeviceTypes : Collections.emptySet());
        users.put(existing.getUsername(), updated);
        save();
        fireChanged();
        return true;
    }

    /** Xóa tài khoản (không cho xóa tài khoản admin mặc định). */
    public synchronized boolean deleteUser(String username) {
        if (username == null) {
            return false;
        }
        String key = username.trim();
        if ("admin".equals(key)) {
            return false;
        }
        UserAccount removed = users.remove(key);
        if (removed != null) {
            save();
            fireChanged();
            return true;
        }
        return false;
    }

    /** Bản sao danh sách tài khoản (sắp xếp: admin trước, sau đó theo tên). */
    public List<UserAccount> listUsers() {
        List<UserAccount> list = new ArrayList<>();
        for (UserAccount acc : users.values()) {
            list.add(acc.copy());
        }
        list.sort(Comparator
                .comparingInt((UserAccount u) -> u.getRole() == Role.ADMIN ? 0 : (u.getRole() == Role.USER ? 1 : 2))
                .thenComparing(UserAccount::getUsername));
        return list;
    }

    public Role getRole(String username) {
        UserAccount acc = username != null ? users.get(username.trim()) : null;
        return acc != null ? acc.getRole() : Role.GUEST;
    }

    public Path getStoragePath() {
        return storagePath;
    }

    // ================= Phân quyền =================

    /**
     * Kiểm tra tài khoản có được phép thực hiện hành động lên phòng/thiết bị hay không.
     * - ADMIN: toàn quyền mọi phòng, mọi lệnh (kể cả "tất cả / hết").
     * - USER: được xem và điều khiển trong các phòng allowedRooms (hoặc mọi phòng nếu allowedRooms rỗng);
     *         không được dùng lệnh targetAll toàn nhà (phải có room hoặc là ADMIN).
     * - GUEST: chỉ được xem trạng thái (QUERY).
     */
    public AuthDecision authorize(String username, String action, String room, boolean targetAll) {
        return authorize(username, action, room, null, targetAll);
    }

    /**
     * Kiểm tra tài khoản có được phép thực hiện hành động lên phòng/loại thiết bị hay không.
     * - ADMIN: toàn quyền mọi phòng, mọi loại thiết bị, mọi lệnh (kể cả "tất cả / hết").
     * - USER: được xem và điều khiển theo allowedRooms & allowedDeviceTypes;
     *         không được dùng lệnh targetAll toàn nhà (phải có room hoặc là ADMIN).
     * - GUEST: chỉ được xem trạng thái (QUERY).
     */
    public AuthDecision authorize(String username, String action, String room,
            String deviceType, boolean targetAll) {
        UserAccount acc = username != null ? users.get(username.trim()) : null;
        if (acc == null) {
            return AuthDecision.deny(ErrorCode.NOT_AUTHENTICATED, "Tài khoản không tồn tại");
        }
        Role role = acc.getRole();
        if (role == Role.ADMIN) {
            return AuthDecision.allow();
        }
        if (ProtocolConstants.ACTION_QUERY.equals(action)) {
            return AuthDecision.allow();
        }
        if (role == Role.GUEST) {
            return AuthDecision.deny(ErrorCode.AUTH_FAILED,
                    "Tài khoản GUEST chỉ được xem trạng thái (QUERY), không được điều khiển thiết bị");
        }
        // Vai trò USER
        if (targetAll && room == null) {
            return AuthDecision.deny(ErrorCode.AUTH_FAILED,
                    "Chỉ tài khoản ADMIN mới được dùng lệnh tất cả/hết cho toàn bộ nhà");
        }
        Set<String> allowedRooms = acc.getAllowedRooms();
        if (allowedRooms.isEmpty()) {
            return AuthDecision.deny(ErrorCode.AUTH_FAILED,
                    "Tài khoản " + username + " chưa được cấp quyền phòng nào");
        }
        if (room != null && !allowedRooms.contains(room)) {
            return AuthDecision.deny(ErrorCode.AUTH_FAILED,
                    "Tài khoản " + username + " không có quyền điều khiển phòng " + room);
        }
        Set<String> allowedTypes = acc.getAllowedDeviceTypes();
        if (allowedTypes != null) {
            if (allowedTypes.isEmpty()) {
                return AuthDecision.deny(ErrorCode.AUTH_FAILED,
                        "Tài khoản " + username + " chưa được cấp quyền loại thiết bị nào");
            }
            if (deviceType != null && !allowedTypes.contains(deviceType)) {
                return AuthDecision.deny(ErrorCode.AUTH_FAILED,
                        "Tài khoản " + username + " không có quyền điều khiển loại thiết bị " + deviceType);
            }
        }
        return AuthDecision.allow();
    }

    // ================= Lưu / Đọc file JSON =================

    private synchronized void loadOrSeed() {
        if (Files.exists(storagePath)) {
            try (Reader r = Files.newBufferedReader(storagePath, StandardCharsets.UTF_8)) {
                Map<String, UserAccount> loaded = GSON.fromJson(r, USERS_MAP_TYPE);
                if (loaded != null && !loaded.isEmpty()) {
                    users.clear();
                    users.putAll(loaded);
                    return;
                }
            } catch (IOException | RuntimeException ex) {
                System.err.println("[AuthService] Không đọc được " + storagePath + ": " + ex.getMessage());
            }
        }
        seedDefaultAccounts();
        save();
    }

    private void seedDefaultAccounts() {
        Set<String> allRooms = new HashSet<>(Arrays.asList(
                CommandParser.ROOM_LIVING,
                CommandParser.ROOM_BEDROOM,
                CommandParser.ROOM_KITCHEN,
                CommandParser.ROOM_BATH));
        Set<String> allTypes = new HashSet<>(Arrays.asList(
                ProtocolConstants.DEVICE_LIGHT,
                ProtocolConstants.DEVICE_FAN,
                ProtocolConstants.DEVICE_AC));
        users.put("admin", new UserAccount(
                "admin", hashPassword(normalizeTransportPassword("admin123")), Role.ADMIN, allRooms, allTypes));
        users.put("client1", new UserAccount(
                "client1", hashPassword(normalizeTransportPassword("123456")), Role.USER, allRooms, allTypes));
        users.put("client2", new UserAccount(
                "client2", hashPassword(normalizeTransportPassword("123456")), Role.USER,
                new HashSet<>(Arrays.asList(CommandParser.ROOM_LIVING, CommandParser.ROOM_BEDROOM)),
                new HashSet<>(Arrays.asList(ProtocolConstants.DEVICE_LIGHT, ProtocolConstants.DEVICE_FAN))));
    }

    private synchronized void save() {
        try {
            Path parent = storagePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Map<String, UserAccount> ordered = new LinkedHashMap<>(users);
            try (Writer w = Files.newBufferedWriter(storagePath, StandardCharsets.UTF_8)) {
                GSON.toJson(ordered, USERS_MAP_TYPE, w);
            }
        } catch (IOException ex) {
            System.err.println("[AuthService] Không lưu được " + storagePath + ": " + ex.getMessage());
        }
    }

    // ================= Băm mật khẩu (SHA-256 + PBKDF2) =================

    /**
     * Chuẩn hóa mật khẩu nhận được thành dạng digest SHA-256 có tiền tố.
     * - Client mới sẽ gửi sẵn "sha256:<hex>" -> giữ nguyên.
     * - Client cũ gửi plain text -> tự động băm SHA-256 trước khi đưa vào PBKDF2.
     */
    private static String normalizeTransportPassword(String rawOrDigest) {
        if (rawOrDigest.startsWith(CLIENT_HASH_PREFIX)) {
            return rawOrDigest;
        }
        return CLIENT_HASH_PREFIX + sha256Hex(rawOrDigest);
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Thiếu thuật toán SHA-256", ex);
        }
    }

    private static String hashPassword(String value) {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] derived = pbkdf2(value, salt);
        return Base64.getEncoder().encodeToString(salt) + ":"
                + Base64.getEncoder().encodeToString(derived);
    }

    private static boolean verifyPassword(String value, String stored) {
        int sep = stored.indexOf(':');
        if (sep <= 0) {
            return false;
        }
        try {
            byte[] salt = Base64.getDecoder().decode(stored.substring(0, sep));
            byte[] expected = Base64.getDecoder().decode(stored.substring(sep + 1));
            byte[] actual = pbkdf2(value, salt);
            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static byte[] pbkdf2(String value, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(value.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException ex) {
            throw new IllegalStateException("Không băm được mật khẩu bằng PBKDF2", ex);
        }
    }
}
