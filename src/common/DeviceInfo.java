package common;

/**
 * Thông tin và trạng thái của một thiết bị. Các trường dùng volatile vì nhiều luồng cùng đọc/ghi.
 *
 * @author Họ tên: Võ Ngọc Đức Mạnh
 *         MSSV: 2380601321
 *         Lớp: 23DTHE5
 */
public class DeviceInfo {

    private String id;     // ví dụ: light_living_room
    private String name;   // ví dụ: Đèn phòng khách
    private String room;   // ví dụ: living_room
    private String type;   // light / fan / ac
    private volatile boolean on;
    private volatile int value;      // nhiệt độ (ac) hoặc tốc độ (fan); đèn thì bỏ qua
    private volatile boolean online;

    /** Gson cần constructor không tham số. */
    public DeviceInfo() {
    }

    public DeviceInfo(String id, String name, String room, String type) {
        this.id = id;
        this.name = name;
        this.room = room;
        this.type = type;
    }

    /** Tạo id theo quy ước loại_phòng, ví dụ makeId("light","living_room") -> light_living_room. */
    public static String makeId(String type, String room) {
        return type + "_" + room;
    }

    /** Bản sao để gửi đi (tránh luồng khác sửa trong lúc đang chuyển thành JSON). */
    public DeviceInfo copy() {
        DeviceInfo d = new DeviceInfo(id, name, room, type);
        d.on = this.on;
        d.value = this.value;
        d.online = this.online;
        return d;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getRoom() { return room; }
    public void setRoom(String room) { this.room = room; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public boolean isOn() { return on; }
    public void setOn(boolean on) { this.on = on; }

    public int getValue() { return value; }
    public void setValue(int value) { this.value = value; }

    public boolean isOnline() { return online; }
    public void setOnline(boolean online) { this.online = online; }

    @Override
    public String toString() {
        return name + " [" + id + "] " + (online ? "online" : "offline")
                + ", " + (on ? "ON" : "OFF") + ", value=" + value;
    }
}