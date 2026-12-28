package server.logic;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Xac thuc don gian: tai khoan Client (dang nhap) va ma bi mat cua thiet bi (khi REGISTER).
 * Tai khoan luu trong bo nho, co vai tai khoan mau de demo; Client co the tu dang ky them.
 *
 * @author Ho ten: Khuong Hong Anh
 *         MSSV: 2380600044
 *         Lop: 23DTHE5
 */
public class AuthService {

    /** Ma bi mat thiet bi phai gui kem khi REGISTER (de nhom doi neu muon). */
    public static final String DEVICE_SECRET = "smarthome2026";

    private final Map<String, String> users = new ConcurrentHashMap<>();

    public AuthService() {
        users.put("admin", "admin123");
        users.put("client1", "123456");
        users.put("client2", "123456");
    }

    /** Dung ten dang nhap va mat khau. */
    public boolean checkLogin(String user, String password) {
        if (user == null || password == null) {
            return false;
        }
        String saved = users.get(user);
        return saved != null && saved.equals(password);
    }

    /** Dung ma bi mat cua thiet bi. */
    public boolean checkDeviceSecret(String secret) {
        return DEVICE_SECRET.equals(secret);
    }

    /**
     * Tao tai khoan moi. Tra ve false neu ten da ton tai, rong, co khoang trang
     * hoac mat khau qua ngan (duoi 4 ky tu).
     */
    public boolean registerUser(String user, String password) {
        if (user == null || password == null) {
            return false;
        }
        user = user.trim();
        if (user.isEmpty() || user.contains(" ") || password.length() < 4) {
            return false;
        }
        return users.putIfAbsent(user, password) == null;
    }
}
