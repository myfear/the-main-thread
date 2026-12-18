//JAVA 25
//DEPS com.google.zxing:core:3.5.4

import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.security.SecureRandom;

import javax.swing.ImageIcon;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.WriterException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.QRCodeWriter;

public class Pair {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int SIZE = 360;

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--self-test")) {
            selfTest();
            IO.println("Pairing QR self-test passed.");
            return;
        }
        if (args.length != 0) {
            throw new IllegalArgumentException("Usage: jbang tools/Pair.java [--self-test]");
        }
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("Run pairing on a trusted desktop with a display.");
        }
        try {
            var image = newPairing();
            SwingUtilities.invokeAndWait(() -> show(image));
        } catch (Exception e) {
            // A library error could include the enrollment URI.
            throw new IllegalStateException("Could not display the pairing QR code.");
        }
    }

    private static BufferedImage newPairing() throws WriterException {
        var random = new SecureRandom();
        var key = new StringBuilder(32);
        // Each independent Base32 symbol contributes five bits, for 160 bits in total.
        for (int i = 0; i < 32; i++) {
            key.append(BASE32.charAt(random.nextInt(BASE32.length())));
        }
        String uri = "otpauth://totp/Family:Callback?secret=" + key
                + "&issuer=Family&algorithm=SHA1&digits=6&period=30";
        var qr = new QRCodeWriter().encode(uri, BarcodeFormat.QR_CODE, SIZE, SIZE);
        var image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_BYTE_BINARY);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                image.setRGB(x, y, qr.get(x, y) ? 0xff000000 : 0xffffffff);
            }
        }
        return image;
    }

    private static void show(BufferedImage image) {
        Object[] content = {
                "Scan with both authenticator apps in private.",
                new ImageIcon(image),
                "Compare the six digits on both phones.",
                "Anyone with this image can generate future codes.",
                "Close when done. This window closes after two minutes."
        };
        var pane = new JOptionPane(content, JOptionPane.PLAIN_MESSAGE);
        var dialog = pane.createDialog("Family callback");
        var timeout = new Timer(120_000, event -> dialog.dispose());
        timeout.setRepeats(false);
        timeout.start();
        dialog.setVisible(true);
        timeout.stop();
        dialog.dispose();
    }

    private static void selfTest() {
        try {
            String first = decode(newPairing());
            String second = decode(newPairing());
            String format = "otpauth://totp/Family:Callback\\?secret=[A-Z2-7]{32}"
                    + "&issuer=Family&algorithm=SHA1&digits=6&period=30";
            if (!first.matches(format) || !second.matches(format) || first.equals(second)) {
                throw new AssertionError("Expected distinct keys and valid TOTP settings.");
            }
        } catch (Exception e) {
            throw new IllegalStateException("Pairing QR round trip failed.");
        }
    }

    private static String decode(BufferedImage image) throws ReaderException {
        int[] pixels = image.getRGB(0, 0, SIZE, SIZE, null, 0, SIZE);
        var source = new RGBLuminanceSource(SIZE, SIZE, pixels);
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
    }
}
