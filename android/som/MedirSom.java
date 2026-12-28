import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import javax.sound.sampled.*;

/**
 * Mede a resposta do alto-falante do Odin com o microfone do PC e sugere a linha "alto" do som.cfg.
 *   java MedirSom.java gera varredura.wav      som de teste: 4 varreduras de 3 s, a 1a mais baixa
 *   java MedirSom.java grava 22 rec.wav        grava o microfone (avisar antes; apagar depois)
 *   java MedirSom.java analisa rec.wav
 *   java MedirSom.java teste
 */
public class MedirSom {
    static final int FS = 48000, T = 3 * FS, PASSO = 4 * FS, INI = FS / 2, VEZES = 4;
    static final double F1 = 60, F2 = 20000, NIVEL = 0.25;
    static final double[] BANDAS = {100,125,160,200,250,315,400,500,630,800,1000,1250,1600,2000,2500,3150,4000,5000,6300,8000,10000,12500,16000};

    static double[] varredura() {
        double[] s = new double[T]; double k = Math.log(F2 / F1), d = T / (double) FS;
        for (int i = 0; i < T; i++) { double t = i / (double) FS, borda = Math.min(1, Math.min(i / 960.0, (T - i) / 480.0)); s[i] = borda * Math.sin(2 * Math.PI * F1 * d / k * (Math.exp(t / d * k) - 1)); }
        return s;
    }
    static double[] sinal() {
        double[] s = varredura(), o = new double[INI + VEZES * PASSO];
        for (int v = 0; v < VEZES; v++) for (int i = 0; i < T; i++) o[INI + v * PASSO + i] = s[i] * NIVEL * (v == 0 ? 0.25 : 1);
        return o;
    }

    static void fft(double[] a, double[] b, boolean inv) {
        int n = a.length;
        for (int i = 1, j = 0; i < n; i++) { int bit = n >> 1; for (; (j & bit) != 0; bit >>= 1) j ^= bit; j ^= bit; if (i < j) { double x = a[i]; a[i] = a[j]; a[j] = x; x = b[i]; b[i] = b[j]; b[j] = x; } }
        for (int len = 2; len <= n; len <<= 1) {
            double an = 2 * Math.PI / len * (inv ? 1 : -1); int h = len / 2; double[] c = new double[h], s = new double[h];
            for (int k = 0; k < h; k++) { c[k] = Math.cos(an * k); s[k] = Math.sin(an * k); }
            for (int i = 0; i < n; i += len) for (int k = 0; k < h; k++) {
                int u = i + k, v = u + h; double x = a[v] * c[k] - b[v] * s[k], y = a[v] * s[k] + b[v] * c[k];
                a[v] = a[u] - x; b[v] = b[u] - y; a[u] += x; b[u] += y; }
        }
        if (inv) for (int i = 0; i < n; i++) { a[i] /= n; b[i] /= n; }
    }

    /** Niveis em dB por faixa de 1/3 de oitava no trecho [de, de+n) da resposta ao impulso. */
    static double[] niveis(double[] ir, int de, int n) {
        int N = 16384; double[] a = new double[N], b = new double[N];
        for (int i = 0; i < n; i++) { int q = de + i; if (q >= 0 && q < ir.length) a[i] = ir[q] * (i < 240 ? i / 240.0 : i > n / 2 ? 0.5 + 0.5 * Math.cos(Math.PI * (i - n / 2) / (n - n / 2.0)) : 1); }
        fft(a, b, false); double[] r = new double[BANDAS.length];
        for (int k = 0; k < r.length; k++) { int lo = (int) Math.ceil(BANDAS[k] / 1.1225 * N / FS), hi = Math.max(lo, (int) (BANDAS[k] * 1.1225 * N / FS)); double e = 0; for (int i = lo; i <= hi; i++) e += a[i] * a[i] + b[i] * b[i]; r[k] = 10 * Math.log10(e / (hi - lo + 1) + 1e-30); }
        return r;
    }
    static double mediana(double[] x) { double[] y = x.clone(); Arrays.sort(y); return y[y.length / 2]; }

    static class Res { double[] resp = new double[BANDAS.length], corr = new double[BANDAS.length]; boolean[] vale = new boolean[BANDAS.length]; List<String> avisos = new ArrayList<>(); String linha; boolean serve = true; }

    static Res analisa(double[] rec) {
        Res r = new Res(); double pico = 0; for (double x : rec) pico = Math.max(pico, Math.abs(x));
        if (pico > 0.98) { r.serve = false; r.avisos.add("gravacao estourou: afaste o Odin ou baixe o volume"); }
        int n = Integer.highestOneBit(rec.length + T) << 1; double[] a = Arrays.copyOf(rec, n), b = new double[n], c = Arrays.copyOf(varredura(), n), d = new double[n];
        fft(a, b, false); fft(c, d, false); double max = 0; for (int i = 0; i < n; i++) max = Math.max(max, c[i] * c[i] + d[i] * d[i]);
        double banda = n / (double) FS;
        for (int i = 0; i < n; i++) { double f = Math.min(i, n - i) / banda, p = c[i] * c[i] + d[i] * d[i], q = p + max * 1e-6, x = (a[i] * c[i] + b[i] * d[i]) / q, y = (b[i] * c[i] - a[i] * d[i]) / q; boolean fora = f < F1 || f > F2; a[i] = fora ? 0 : x; b[i] = fora ? 0 : y; }
        fft(a, b, true);
        // as tres varreduras fortes chegam a 4 s uma da outra: acha o inicio que explica as tres
        double[] env = new double[rec.length]; for (int i = 0; i < env.length; i++) env[i] = Math.abs(a[i]);
        int t0 = -1; double melhor = 0;
        for (int i = PASSO; i + 2 * PASSO + 64 < env.length; i++) { double v = 1; for (int k = 0; k < 3; k++) { double m = 0; for (int j = 0; j < 48; j += 3) m = Math.max(m, env[i + k * PASSO + j]); v = Math.min(k == 0 ? m : v, m); } if (v > melhor) { melhor = v; t0 = i; } }
        if (t0 < 0) { r.serve = false; r.avisos.add("nao achei o som de teste na gravacao"); return r; }
        for (int j = 0, b0 = t0; j < 48; j++) if (env[b0 + j] > env[t0]) t0 = b0 + j;
        int de = t0 - 480, tam = 4800; double[][] m = new double[3][];
        for (int k = 0; k < 3; k++) m[k] = niveis(a, de + k * PASSO, tam);
        double[] fraca = niveis(a, de - PASSO, tam), ruido = niveis(a, de + 2 * FS, tam), queda = new double[BANDAS.length]; int validas = 0, q = 0; double espalha = 0;
        for (int i = 0; i < BANDAS.length; i++) {
            r.resp[i] = (m[0][i] + m[1][i] + m[2][i]) / 3; r.vale[i] = r.resp[i] - ruido[i] > 12; if (r.vale[i]) { validas++; espalha = Math.max(espalha, Math.max(m[0][i], Math.max(m[1][i], m[2][i])) - Math.min(m[0][i], Math.min(m[1][i], m[2][i]))); }
            if (BANDAS[i] >= 500 && BANDAS[i] <= 5000 && fraca[i] - ruido[i] > 10) queda[q++] = r.resp[i] - fraca[i];
        }
        if (validas < 12) { r.serve = false; r.avisos.add("muito ruido: so " + validas + " de " + BANDAS.length + " faixas aproveitaveis"); }
        if (espalha > 3) { r.serve = false; r.avisos.add(String.format(Locale.US, "as 3 medidas diferem ate %.1f dB: algo mexeu no som", espalha)); }
        if (q < 4) r.avisos.add("nao deu para conferir se o microfone altera o volume sozinho");
        else { double dif = mediana(Arrays.copyOf(queda, q)); if (Math.abs(dif - 12.04) > 2) { r.serve = false; r.avisos.add(String.format(Locale.US, "o som mais baixo devia cair 12 dB e caiu %.1f: desligue as melhorias do microfone no Windows", dif)); } }
        if (r.serve) corrige(r); return r;
    }

    /** Correcao parcial: corta sobras, levanta pouco, nao tenta criar grave que o alto-falante nao tem. */
    static void corrige(Res r) {
        double[] meio = new double[BANDAS.length]; int q = 0; for (int i = 0; i < meio.length; i++) if (r.vale[i] && BANDAS[i] >= 300 && BANDAS[i] <= 8000) meio[q++] = r.resp[i];
        double ref = mediana(Arrays.copyOf(meio, q)); int n = BANDAS.length, base = 0;
        for (int i = 0; i < n; i++) r.resp[i] -= ref;
        while (base < n && (!r.vale[base] || r.resp[base] < -10)) base++; // abaixo daqui o alto-falante nao alcanca
        double[] g = new double[n]; for (int i = base; i < n; i++) if (r.vale[i]) { double lim = BANDAS[i] > 10000 ? 2 : 4; g[i] = Math.max(BANDAS[i] > 10000 ? -2 : -9, Math.min(lim, -0.7 * r.resp[i])); }
        for (int i = 0; i < base; i++) g[i] = Math.min(0, base < n ? g[base] : 0);
        double top = -99; for (int i = 0; i < n; i++) { double e = g[Math.max(0, i - 1)], d = g[Math.min(n - 1, i + 1)]; r.corr[i] = (e + 2 * g[i] + d) / 4; top = Math.max(top, r.corr[i]); }
        StringBuilder s = new StringBuilder("alto"); for (int i = 0; i < n; i++) { r.corr[i] = Math.max(-15, r.corr[i] - top); s.append(String.format(Locale.US, " %.0f:%.1f", BANDAS[i], Math.min(0, r.corr[i]) + 0.0)); } r.linha = s.toString().replace(":-0.0", ":0.0");
    }

    static void mostra(Res r) {
        for (String a : r.avisos) System.out.println("AVISO: " + a);
        if (!r.serve) { System.out.println("MEDIDA NAO SERVE"); return; }
        System.out.println("   Hz  medido  ajuste"); for (int i = 0; i < BANDAS.length; i++) System.out.printf(Locale.US, "%5.0f  %+5.1f%s  %+5.1f%n", BANDAS[i], r.resp[i], r.vale[i] ? " " : "?", r.corr[i]);
        System.out.println(r.linha);
    }

    static void salva(double[] x, int canais, File f) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(x.length * canais * 2).order(ByteOrder.LITTLE_ENDIAN); for (double v : x) for (int c = 0; c < canais; c++) b.putShort((short) Math.round(32767 * Math.max(-1, Math.min(1, v))));
        AudioFormat q = new AudioFormat(FS, 16, canais, true, false); AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(b.array()), q, x.length), AudioFileFormat.Type.WAVE, f);
    }
    static double[] abre(File f) throws Exception {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) { AudioFormat q = in.getFormat(); if (q.getSampleRate() != FS || q.getSampleSizeInBits() != 16) throw new IOException("preciso de 48 kHz, 16 bits"); ByteBuffer b = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN); int c = q.getChannels(); double[] x = new double[b.remaining() / 2 / c]; for (double[] y = x; b.remaining() >= 2 * c; ) { int i = b.position() / 2 / c; y[i] = b.getShort() / 32768.0; b.position((i + 1) * 2 * c); } return x; }
    }
    static void grava(int s, File f) throws Exception {
        AudioFormat q = new AudioFormat(FS, 16, 1, true, false); TargetDataLine l = AudioSystem.getTargetDataLine(q); l.open(q); l.start(); System.out.println("gravando"); System.out.flush();
        byte[] b = new byte[s * FS * 2]; for (int i = 0; i < b.length; ) i += l.read(b, i, Math.min(9600, b.length - i)); l.close();
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(b), q, b.length / 2), AudioFileFormat.Type.WAVE, f); System.out.println("gravado");
    }

    // ---- teste: um "alto-falante" conhecido, com eco, ruido e atraso, passa pela mesma conta
    static double[] biquad(double[] x, double[] k) { double[] y = new double[x.length]; double a = 0, b = 0, c = 0, d = 0; for (int i = 0; i < x.length; i++) { double v = k[0] * x[i] + k[1] * a + k[2] * b - k[3] * c - k[4] * d; b = a; a = x[i]; d = c; c = v; y[i] = v; } return y; }
    static double[] sino(double f, double g, double q) { double A = Math.pow(10, g / 40), w = 2 * Math.PI * f / FS, al = Math.sin(w) / 2 / q, z = 1 + al / A; return new double[]{(1 + al * A) / z, -2 * Math.cos(w) / z, (1 - al * A) / z, -2 * Math.cos(w) / z, (1 - al / A) / z}; }
    static double[] passaAlta(double f) { double w = 2 * Math.PI * f / FS, al = Math.sin(w) / 1.4142, c = Math.cos(w), z = 1 + al; return new double[]{(1 + c) / 2 / z, -(1 + c) / z, (1 + c) / 2 / z, -2 * c / z, (1 - al) / z}; }
    static double dB(double[] k, double f) { double w = 2 * Math.PI * f / FS, a = k[0] + k[1] * Math.cos(w) + k[2] * Math.cos(2 * w), b = k[1] * Math.sin(w) + k[2] * Math.sin(2 * w), c = 1 + k[3] * Math.cos(w) + k[4] * Math.cos(2 * w), d = k[3] * Math.sin(w) + k[4] * Math.sin(2 * w); return 10 * Math.log10((a * a + b * b) / (c * c + d * d)); }
    static double[] sala(double[] som, double ruido, boolean agc) {
        Random z = new Random(7); double[] o = new double[22 * FS]; int at = 83123; for (int i = 0; i < som.length; i++) { double v = som[i]; if (agc && i < INI + PASSO) v *= 3; o[at + i] += v * 0.5; o[at + i + 200] += v * 0.12; o[at + i + 700] += v * 0.08; }
        for (int i = 0; i < o.length; i++) o[i] = Math.max(-1, Math.min(1, o[i] + ruido * z.nextGaussian())); return o;
    }
    static void teste() {
        double[] pa = passaAlta(280), so = sino(2500, 8, 1.2), bu = sino(700, -5, 1.5), som = biquad(biquad(biquad(sinal(), pa), so), bu);
        Res r = analisa(sala(som, 0.001, false)); mostra(r); certo(r.serve, "medida limpa");
        double[] real = new double[BANDAS.length], dif = new double[BANDAS.length]; int q = 0; for (int i = 0; i < real.length; i++) { real[i] = dB(pa, BANDAS[i]) + dB(so, BANDAS[i]) + dB(bu, BANDAS[i]); if (BANDAS[i] >= 250) dif[q++] = r.resp[i] - real[i]; }
        double ref = mediana(Arrays.copyOf(dif, q)), pior = 0; for (int i = 0; i < q; i++) pior = Math.max(pior, Math.abs(dif[i] - ref)); System.out.printf(Locale.US, "pior erro acima de 250 Hz: %.1f dB%n", pior); certo(pior < 2, "erro");
        certo(r.corr[14] < r.corr[8] - 5, "corta 2500 em relacao a 630"); for (double g : r.corr) certo(g <= 1e-9 && g >= -15, "so corta");
        certo(!analisa(sala(som, 0.3, false)).serve, "ruido demais recusado"); certo(!analisa(sala(som, 0.001, true)).serve, "volume automatico recusado");
        double[] forte = som.clone(); for (int i = 0; i < forte.length; i++) forte[i] *= 12; certo(!analisa(sala(forte, 0.001, false)).serve, "estouro recusado"); certo(!analisa(sala(new double[som.length], 0.001, false)).serve, "silencio recusado");
        System.out.println("teste ok");
    }
    static void certo(boolean b, String q) { if (!b) throw new AssertionError(q); }

    public static void main(String[] a) throws Exception {
        switch (a.length > 0 ? a[0] : "") {
            case "gera": salva(sinal(), 2, new File(a[1])); break;
            case "grava": grava(Integer.parseInt(a[1]), new File(a[2])); break;
            case "analisa": Res r = analisa(abre(new File(a[1]))); mostra(r); System.exit(r.serve ? 0 : 1);
            case "teste": teste(); break;
            default: System.out.println("gera arq.wav | grava segundos arq.wav | analisa arq.wav | teste");
        }
    }
}
