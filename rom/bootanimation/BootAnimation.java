import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;
import java.util.zip.*;
import javax.imageio.*;
import javax.imageio.stream.ImageOutputStream;

/**
 * Draws rom/package/bootanimation.zip: light traces the V, fills it, and a glint
 * keeps crossing it until Android is ready.
 *
 *   java rom/bootanimation/BootAnimation.java <repository>
 *
 * It also writes the launcher's boot_mark.png, the first frame of the loop:
 * BootScreen shows it while the launcher is not ready.
 *
 *   java rom/bootanimation/BootAnimation.java <repository> <empty folder>
 *
 * draws the opposite instead, for when the console turns off: the light runs
 * down the V and goes out at its tip. Farewell.java makes one file of the frames.
 */
class BootAnimation {
    static final int W = 800, H = 760, LEFT = 560, TOP = 160; // the part of the 1920x1080 screen that is drawn
    static final int FPS = 30, INTRO = 66, LOOP = 72, FAREWELL = 66;
    static final double[][] LEFT_ARM = {{122, 48}, {249, 48}, {328, 221}, {285, 319}};
    static final double[][] RIGHT_ARM = {{357, 48}, {519, 48}, {332, 373}, {303, 373}, {281, 325}, {400, 121}};
    static final double DX = 80, DY = 90; // from the coordinates above to ours

    static float[] fill, right, text, near, mid, wide, edge, along;

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        right = polygon(RIGHT_ARM);
        fill = polygon(LEFT_ARM);
        for (int i = 0; i < fill.length; i++) fill[i] = Math.min(1, fill[i] + right[i]);
        text = letters(root.resolve("android/launcher/app/src/main/res/font/figtree.ttf"));
        near = blur(fill, 7);
        mid = blur(fill, 26);
        wide = blur(fill, 60);
        outline();

        if (args.length > 1) {
            Path folder = Path.of(args[1]);
            IntStream.range(0, FAREWELL).parallel().forEach(i -> {
                try {
                    Files.write(folder.resolve(String.format("%03d.png", i)), encode(farewell(i)));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            return;
        }

        byte[][] png = new byte[INTRO + LOOP][];
        IntStream.range(0, png.length).parallel().forEach(i -> png[i] = encode(frame(i)));
        String trim = W + "x" + H + "+" + LEFT + "+" + TOP + "\n";
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(root.resolve("rom/package/bootanimation.zip"))))) {
            zip.setMethod(ZipOutputStream.STORED); // Android maps the frames straight from the file
            // c: the V is always completed. p: leaves as soon as Android is ready.
            put(zip, "desc.txt", ("1920 1080 " + FPS + "\nc 1 0 part0\np 0 0 part1\n").getBytes(StandardCharsets.US_ASCII));
            put(zip, "part0/trim.txt", trim.repeat(INTRO).getBytes(StandardCharsets.US_ASCII));
            for (int i = 0; i < INTRO; i++) put(zip, String.format("part0/%03d.png", i), png[i]);
            put(zip, "part1/trim.txt", trim.repeat(LOOP).getBytes(StandardCharsets.US_ASCII));
            for (int i = 0; i < LOOP; i++) put(zip, String.format("part1/%03d.png", i), png[INTRO + i]);
        }
        Files.write(root.resolve("android/launcher/app/src/main/res/drawable-nodpi/boot_mark.png"), png[INTRO]);
    }

    static BufferedImage frame(int index) {
        double t = index / (double) FPS;
        double trace = ease(t / 1.0);
        double rise = ease((t - .75) / .75);
        double flash = t < 1.35 ? ease((t - .95) / .4) : Math.exp(-(t - 1.35) * 4.5);
        if (index >= INTRO) flash = 0;
        double phase = Math.floorMod(index - INTRO, LOOP) / (double) LOOP;
        double breath = index < INTRO ? 0 : .5 - .5 * Math.cos(2 * Math.PI * phase);
        double glint = index < INTRO ? -9 : -.25 + 1.9 * Math.min(1, phase / .72);
        return draw(trace, rise, flash, breath, glint, .15 + .85 * (1 - ease((t - 1.2) / .6)), t - 1.15, embers(phase, ease((t - 1.0) / 1.0)));
    }

    static BufferedImage farewell(int index) {
        double t = index / (double) FPS, out = 1 - ease((t - 1.45) / .6);
        double rise = 1 - 1.3 * ease((t - .45) / 1.05); // below zero: no glow stays under the tip
        double flash = .22 * Math.exp(-Math.pow((t - .42) / .16, 2));
        double line = .15 + .85 * ease((t - .4) / .4);
        // The word leaves from its end, and is gone before the V is empty.
        return draw(out, rise, flash, 0, -.25 + 1.9 * t / .6, line, .85 - 1.25 * t, embers(.35 + .3 * t, 1 - ease(t / 1.6)));
    }

    /** [line0]: how strong the outline is. [word0]: seconds since the word began to appear. */
    static BufferedImage draw(double trace, double rise, double flash, double breath, double glint, double line0, double word0, double[][] embers) {
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = y * W + x;
            double v = (y - DY - 48) / 325.0;                      // 0 at the top of the V, 1 at its tip
            double lit = smooth((rise * 1.35 - (1 - v)) / .3);     // the light rises from the tip
            double front = rise <= 0 || rise >= 1 ? 0 : Math.exp(-Math.pow((rise * 1.35 - .15 - (1 - v)) / .09, 2));

            double r = 0, g = 0, b = 0;
            double glow = lit * (1 + .35 * breath + 1.7 * flash);
            double halo = near[i] * .20 + mid[i] * .22 + wide[i] * .26;
            r += halo * glow * .10; g += halo * glow * .62; b += halo * glow * .70;

            double body = fill[i] * lit, shade = .80 + .20 * right[i];
            double d = Math.max(0, Math.min(1, v));
            r = r * (1 - body) + body * shade * mix(.46, .10, d);
            g = g * (1 - body) + body * shade * mix(1.00, .72, d);
            b = b * (1 - body) + body * shade * mix(.93, .86, d);
            double white = body * (.85 * flash);
            double hot = fill[i] * front * .9;
            double s = (x - DX - 122) / 397.0 + .45 * v;           // a slanted band
            double shine = Math.exp(-Math.pow((s - glint) / .10, 2));
            white += body * shine * .85;
            double spill = near[i] * (1 - body) * shine * .35;

            double line = 0;
            if (along[i] < trace) line = edge[i] * (.55 + .45 * Math.exp(-(trace - along[i]) * 9));
            line *= line0;
            double head = trace > 0 && trace < 1 ? edge[i] * Math.exp(-Math.pow((along[i] - trace) / .02, 2)) * 1.4 : 0;

            double add = white + hot + head;
            r += add * .95 + line * .45 + spill * .3; g += add + line * .97 + spill; b += add + line * .95 + spill;

            for (double[] e : embers) {
                double q = (x - e[0]) * (x - e[0]) + (y - e[1]) * (y - e[1]);
                if (q > 260) continue;
                double k = (Math.exp(-q / (e[2] * e[2])) + .22 * Math.exp(-q / 45)) * e[3] * (1 - .8 * body);
                r += k * .55; g += k; b += k * .92;
            }

            double shown = ease((word0 - x / (double) W * .45) / .4);
            double word = text[i] * shown * (.80 + .20 * Math.exp(-Math.pow((x / (double) W + .1 - glint * .75) / .10, 2)));
            r = r * (1 - word) + word; g = g * (1 - word) + word; b = b * (1 - word) + word;
            if (word > 0) { r *= 1 - .2 * text[i]; g *= 1 - .14 * text[i]; b *= 1 - .12 * text[i]; }

            // Pure black at the border of what is drawn, whatever the glow does.
            double border = smooth(Math.min(Math.min(x, W - 1 - x), Math.min(y, H - 1 - y)) / 70.0);
            // Hides the steps of the dark glow; inside the letters it would only make the file bigger.
            double noise = body > 0 ? 0 : ((x * 5 + y * 3 & 7) + .5) / 8 - .5;
            out.setRGB(x, y, level(r * border, noise) << 16 | level(g * border, noise) << 8 | level(b * border, noise));
        }
        return out;
    }

    static int level(double c, double noise) {
        c = c * 255;
        return c < .5 ? 0 : (int) Math.max(0, Math.min(255, Math.round(c + noise * .9)));
    }

    /** Sparks that rise and fade; the last instant of the loop meets the first. */
    static double[][] embers(double phase, double strength) {
        Random random = new Random(13);
        double[][] all = new double[26][];
        for (int i = 0; i < all.length; i++) {
            double x = 120 + random.nextDouble() * (W - 240), from = 330 + random.nextDouble() * 180;
            double climb = 150 + random.nextDouble() * 150, sway = 6 + random.nextDouble() * 12;
            double size = 1.1 + random.nextDouble() * 1.3, bright = .25 + random.nextDouble() * .5;
            double p = (phase + random.nextDouble()) % 1;
            all[i] = new double[] {x + sway * Math.sin(2 * Math.PI * p + i), from - climb * p, size, bright * strength * Math.pow(Math.sin(Math.PI * p), 1.5)};
        }
        return all;
    }

    /** How close each pixel is to the outline, and how far along it, from the tip up. */
    static void outline() {
        edge = new float[W * H];
        along = new float[W * H];
        for (double[][] shape : new double[][][] {LEFT_ARM, RIGHT_ARM}) {
            int n = shape.length;
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
                double best = 1e9, bx = 0, by = 0;
                for (int k = 0; k < n; k++) {
                    double ax = shape[k][0] + DX, ay = shape[k][1] + DY, ex = shape[(k + 1) % n][0] + DX - ax, ey = shape[(k + 1) % n][1] + DY - ay;
                    double u = Math.max(0, Math.min(1, ((x + .5 - ax) * ex + (y + .5 - ay) * ey) / (ex * ex + ey * ey)));
                    double px = ax + u * ex, py = ay + u * ey, q = Math.hypot(x + .5 - px, y + .5 - py);
                    if (q < best) { best = q; bx = px; by = py; }
                }
                float light = (float) (Math.exp(-best * best / 2.2) + .28 * Math.exp(-best * best / 70));
                int i = y * W + x;
                if (light > edge[i]) {
                    edge[i] = light;
                    // Climbs both arms at once, then closes along the top.
                    double up = (373 + DY - by) / 325, across = Math.abs(bx - DX - 311) / 210;
                    along[i] = (float) (.86 * up + .13 * across);
                }
            }
        }
    }

    static float[] polygon(double[][] points) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i < points.length; i++) {
            if (i == 0) path.moveTo(points[i][0] + DX, points[i][1] + DY); else path.lineTo(points[i][0] + DX, points[i][1] + DY);
        }
        path.closePath();
        return mask(g -> g.fill(path));
    }

    static float[] letters(Path file) throws Exception {
        Font font = Font.createFont(Font.TRUETYPE_FONT, file.toFile()).deriveFont(42f);
        String word = "VALHALLA OS";
        double spacing = 10.5, width = -spacing;
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY);
        FontMetrics m = probe.createGraphics().getFontMetrics(font);
        for (char c : word.toCharArray()) width += m.charWidth(c) + spacing;
        double start = W / 2.0 - width / 2;
        return mask(g -> {
            g.setFont(font);
            double x = start;
            for (char c : word.toCharArray()) { g.drawString(String.valueOf(c), (float) x, 627f); x += m.charWidth(c) + spacing; }
        });
    }

    interface Painter { void paint(Graphics2D g); }

    static float[] mask(Painter painter) {
        int k = 4;
        BufferedImage big = new BufferedImage(W * k, H * k, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = big.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(k, k);
        g.setColor(Color.WHITE);
        painter.paint(g);
        float[] out = new float[W * H];
        for (int y = 0; y < H * k; y++) for (int x = 0; x < W * k; x++) out[y / k * W + x / k] += big.getRaster().getSample(x, y, 0) / 255f / (k * k);
        return out;
    }

    static float[] blur(float[] in, double sigma) {
        int n = (int) Math.ceil(sigma * 3);
        float[] kernel = new float[2 * n + 1];
        float sum = 0;
        for (int i = -n; i <= n; i++) sum += kernel[i + n] = (float) Math.exp(-i * i / (2 * sigma * sigma));
        float[] half = new float[W * H], out = new float[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) for (int i = Math.max(-n, -x); i <= Math.min(n, W - 1 - x); i++) half[y * W + x] += in[y * W + x + i] * kernel[i + n] / sum;
        for (int y = 0; y < H; y++) for (int i = Math.max(-n, -y); i <= Math.min(n, H - 1 - y); i++) for (int x = 0; x < W; x++) out[y * W + x] += half[(y + i) * W + x] * kernel[i + n] / sum;
        return out;
    }

    static double mix(double a, double b, double t) { return a + (b - a) * t; }
    static double smooth(double t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }
    static double ease(double t) { return smooth(t); }

    static byte[] encode(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
            ImageWriteParam small = writer.getDefaultWriteParam();
            small.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            small.setCompressionQuality(0);
            try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(stream);
                writer.write(null, new IIOImage(image, null, null), small);
            }
            writer.dispose();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        CRC32 crc = new CRC32();
        crc.update(data);
        entry.setSize(data.length);
        entry.setCrc(crc.getValue());
        entry.setTime(1230768000000L); // the same file every time
        zip.putNextEntry(entry);
        zip.write(data);
        zip.closeEntry();
    }
}
