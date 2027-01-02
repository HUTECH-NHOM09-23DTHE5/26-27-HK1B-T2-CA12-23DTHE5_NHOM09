package client.voice;

import java.awt.AWTException;
import java.awt.Robot;
import java.awt.event.KeyEvent;

/**
 * Nhập lệnh bằng giọng nói qua tính năng Voice Typing của Windows (Win + H):
 * chữ nhận dạng được gõ thẳng vào ô đang có con trỏ. Cần Internet và bộ gõ tiếng Việt.
 *
 * @author Họ tên: Nguyễn Thái Phong
 *         MSSV: 2380615004
 *         Lớp: 23DTHE5
 */
public class SpeechService {

    public boolean isSupported() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    /** Mở thanh Voice Typing. Người gọi phải đặt con trỏ vào ô nhập trước. */
    public boolean start() {
        if (!isSupported()) {
            return false;
        }
        try {
            Robot robot = new Robot();
            robot.keyPress(KeyEvent.VK_WINDOWS);
            robot.keyPress(KeyEvent.VK_H);
            robot.keyRelease(KeyEvent.VK_H);
            robot.keyRelease(KeyEvent.VK_WINDOWS);
            return true;
        } catch (AWTException | RuntimeException ex) {
            return false;
        }
    }
}
