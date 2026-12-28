package client.voice;

import java.awt.AWTException;
import java.awt.Robot;
import java.awt.event.KeyEvent;

/**
 * Nhap lenh bang giong noi qua tinh nang Voice Typing cua Windows (Win + H):
 * chu nhan dang duoc go thang vao o dang co con tro. Can Internet va bo go tieng Viet.
 *
 * @author Ho ten: Thai Phong [dien day du]
 *         MSSV: [dien MSSV]
 *         Lop: 23DTHE5
 */
public class SpeechService {

    public boolean isSupported() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    /** Mo thanh Voice Typing. Nguoi goi phai dat con tro vao o nhap truoc. */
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
