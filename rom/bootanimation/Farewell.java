import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Makes one animated WebP of BootAnimation's farewell frames. It runs on an
 * Android device or emulator, which has the encoder:
 *
 *   CLASSPATH=farewell.jar app_process / Farewell <folder with the frames> <out.webp>
 */
class Farewell {
    public static void main(String[] args) throws IOException {
        File[] frames = new File(args[0]).listFiles((d, n) -> n.endsWith(".png"));
        Arrays.sort(frames);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        int w = 0, h = 0;
        for (int i = 0; i < frames.length; i++) {
            Bitmap picture = BitmapFactory.decodeFile(frames[i].getPath());
            w = picture.getWidth();
            h = picture.getHeight();
            ByteArrayOutputStream still = new ByteArrayOutputStream();
            picture.compress(Bitmap.CompressFormat.WEBP_LOSSY, 92, still);
            ByteArrayOutputStream frame = new ByteArrayOutputStream();
            // Position 0,0; size; time; 2: replaces the frame before it.
            int ms = (i + 1) * 1000 / 30 - i * 1000 / 30;
            for (int v : new int[] {0, 0, w - 1, h - 1, ms}) three(frame, v);
            frame.write(2);
            frame.write(image(still.toByteArray()));
            chunk(body, "ANMF", frame.toByteArray());
        }
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write("WEBP".getBytes(StandardCharsets.US_ASCII));
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        head.write(new byte[] {2, 0, 0, 0}); // animated
        three(head, w - 1);
        three(head, h - 1);
        chunk(all, "VP8X", head.toByteArray());
        chunk(all, "ANIM", new byte[] {0, 0, 0, -1, 1, 0}); // black, once
        all.write(body.toByteArray());
        try (OutputStream out = new FileOutputStream(args[1])) {
            ByteArrayOutputStream file = new ByteArrayOutputStream();
            chunk(file, "RIFF", all.toByteArray());
            file.writeTo(out);
        }
    }

    /** The picture's own chunk, without a colour profile or the like. */
    static byte[] image(byte[] webp) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(webp).order(ByteOrder.LITTLE_ENDIAN);
        for (int at = 12; at + 8 <= webp.length; ) {
            int size = in.getInt(at + 4), whole = 8 + size + (size & 1);
            if (new String(webp, at, 4, StandardCharsets.US_ASCII).equals("VP8 ")) return Arrays.copyOfRange(webp, at, at + whole);
            at += whole;
        }
        throw new IOException("no picture");
    }

    static void three(ByteArrayOutputStream out, int v) {
        out.write(v);
        out.write(v >> 8);
        out.write(v >> 16);
    }

    static void chunk(ByteArrayOutputStream out, String name, byte[] data) throws IOException {
        out.write(name.getBytes(StandardCharsets.US_ASCII));
        out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.length).array());
        out.write(data);
        if ((data.length & 1) == 1) out.write(0);
    }
}
