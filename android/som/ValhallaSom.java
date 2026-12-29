import android.media.*;
import android.media.audiofx.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Equalizador fixo do Valhalla. Roda como root por app_process, ligado pelo som.sh, e vale para
 * tudo que o Android mistura (sessao 0). So diminui faixas (nenhum ganho passa de 0 dB), entao
 * nao distorce por excesso de volume.
 *   roda som.cfg | toca arquivo.wav | atraso | teste
 * Enquanto existir som.direto ao lado do som.cfg (jogo pesado, criado pelo teto.sh), solta o
 * efeito: com qualquer efeito global o Android nega o caminho rapido e o som atrasa.
 * som.cfg:  motor fino|simples      alto 100:-3 1000:0 ...      fone ...      (Hz:dB)
 */
public class ValhallaSom {
    static final Set<Integer> FONE = new HashSet<>(Arrays.asList(3, 4, 7, 8, 11, 22, 23, 26, 30)); // fio, usb, bluetooth, aparelho auditivo, BLE
    static final Set<Integer> TV = new HashSet<>(Arrays.asList(5, 6, 9, 10, 13, 27, 29));          // linha, hdmi, dock, BLE caixa
    static final int FAIXAS = 32;
    // O efeito guarda 4 blocos. Video sai de 3840 em 3840 amostras: com 5 ms (4 x 256) o resto era jogado fora e picotava.
    static final float QUADRO_MS = 21f; // blocos de 1024, guarda 4096

    static class Cfg { boolean fino = true; TreeMap<Double, Double> alto, fone; }

    static Cfg le(List<String> linhas) {
        Cfg c = new Cfg();
        for (String l : linhas) {
            String[] p = l.replaceFirst("#.*", "").trim().split("\\s+");
            if (p[0].isEmpty()) continue;
            if (p[0].equals("motor") && p.length == 2 && p[1].matches("fino|simples")) { c.fino = p[1].equals("fino"); continue; }
            if (!p[0].matches("alto|fone")) throw new IllegalArgumentException("linha: " + l);
            TreeMap<Double, Double> m = new TreeMap<>();
            for (int i = 1; i < p.length; i++) {
                String[] q = p[i].split(":"); double f = Double.parseDouble(q[0]), g = Double.parseDouble(q[1]);
                if (!(f >= 20 && f <= 20000 && g <= 0 && g >= -15)) throw new IllegalArgumentException("fora da faixa: " + p[i]);
                m.put(f, g);
            }
            if (p[0].equals("alto")) c.alto = m; else c.fone = m;
        }
        return c;
    }

    /** Ganho em f, em linha reta entre os pontos na escala do ouvido (oitavas). */
    static double ganho(TreeMap<Double, Double> m, double f) {
        Map.Entry<Double, Double> a = m.floorEntry(f), b = m.ceilingEntry(f);
        if (a == null) return b.getValue();
        if (b == null || a.getKey().equals(b.getKey())) return a.getValue();
        return a.getValue() + (b.getValue() - a.getValue()) * Math.log(f / a.getKey()) / Math.log(b.getKey() / a.getKey());
    }

    static double corte(int i) { return 60 * Math.pow(20000 / 60.0, i / (double) FAIXAS); }

    static AudioEffect cria(boolean fino, TreeMap<Double, Double> m) {
        if (!fino) {
            Equalizer e = new Equalizer(Integer.MAX_VALUE, 0);
            for (short b = 0; b < e.getNumberOfBands(); b++) e.setBandLevel(b, (short) Math.round(100 * ganho(m, e.getCenterFreq(b) / 1000.0)));
            e.setEnabled(true); return e;
        }
        DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, FAIXAS, false, 0, false, 0, false).setPreferredFrameDuration(QUADRO_MS).build();
        DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, true, FAIXAS);
        for (int i = 0; i < FAIXAS; i++)
            eq.setBand(i, new DynamicsProcessing.EqBand(true, (float) corte(i + 1), (float) ganho(m, Math.sqrt(corte(i) * corte(i + 1)))));
        cfg.setPreEqAllChannelsTo(eq);
        DynamicsProcessing d = new DynamicsProcessing(Integer.MAX_VALUE, 0, cfg); d.setEnabled(true); return d;
    }

    static String saida(AudioManager am) {
        boolean tv = false;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) { if (FONE.contains(d.getType())) return "fone"; tv |= TV.contains(d.getType()); }
        return tv ? "tv" : "alto";
    }

    static void diz(String s) { System.out.println(new java.text.SimpleDateFormat("dd/MM HH:mm:ss").format(new Date()) + " " + s); System.out.flush(); }
    static final Object ACORDA = new Object();

    static void roda(File arq) throws Exception {
        android.os.HandlerThread h = new android.os.HandlerThread("saidas"); h.start();
        AudioManager am = (AudioManager) contexto().getSystemService("audio");
        am.registerAudioDeviceCallback(new AudioDeviceCallback() {
            @Override public void onAudioDevicesAdded(AudioDeviceInfo[] a) { synchronized (ACORDA) { ACORDA.notifyAll(); } }
            @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] a) { synchronized (ACORDA) { ACORDA.notifyAll(); } }
        }, new android.os.Handler(h.getLooper()));
        File direto = new File(arq.getParentFile(), "som.direto");
        android.os.FileObserver olho = new android.os.FileObserver(arq.getParent(),
                android.os.FileObserver.CREATE | android.os.FileObserver.DELETE) {
            @Override public void onEvent(int e, String nome) { if ("som.direto".equals(nome)) synchronized (ACORDA) { ACORDA.notifyAll(); } }
        };
        olho.startWatching();
        AudioEffect fx = null; String atual = ""; long lido = -1; Cfg c = null; int falhas = 0;
        while (true) {
            String nova = atual;
            try {
                if (arq.lastModified() != lido) { lido = arq.lastModified(); try { c = le(Files.readAllLines(arq.toPath())); atual = ""; } catch (Exception e) { diz("som.cfg com erro, mantido o anterior: " + e.getMessage()); } }
                nova = direto.exists() ? "direto" : saida(am);
                boolean ok = true;
                if (fx != null) try { ok = fx.getEnabled() && fx.hasControl(); } catch (RuntimeException e) { ok = false; } // o servico de som reiniciou
                if (c != null && (!nova.equals(atual) || !ok)) {
                    if (fx != null) { try { fx.release(); } catch (RuntimeException e) { } fx = null; }
                    TreeMap<Double, Double> m = nova.equals("alto") ? c.alto : nova.equals("fone") ? c.fone : null;
                    if (m != null && !m.isEmpty()) {
                        fx = cria(c.fino, m);
                        if (!fx.hasControl()) throw new IllegalStateException("outro app controla o som");
                        diz("ligado: " + nova + (c.fino ? ", motor fino" : ", motor simples"));
                    } else diz("sem ajuste: " + nova);
                    atual = nova;
                }
                falhas = 0;
            } catch (RuntimeException e) {
                if (falhas++ < 3) diz("falhou: " + e);
                if (fx != null) { try { fx.release(); } catch (RuntimeException x) { } fx = null; }
                atual = "";
            }
            synchronized (ACORDA) { ACORDA.wait(falhas > 0 ? Math.min(60000, 2000L << Math.min(falhas, 5)) : 5000); }
        }
    }

    /** Um processo de app_process nao tem contexto: pede o do sistema. */
    static android.content.Context contexto() throws Exception {
        if (android.os.Looper.myLooper() == null) android.os.Looper.prepareMainLooper();
        Class<?> t = Class.forName("android.app.ActivityThread");
        java.lang.reflect.Constructor<?> c = t.getDeclaredConstructor(); c.setAccessible(true); Object o = c.newInstance();
        java.lang.reflect.Field f = t.getDeclaredField("sCurrentActivityThread"); f.setAccessible(true); f.set(null, o);
        return (android.content.Context) t.getMethod("getSystemContext").invoke(o);
    }

    static AudioTrack trilha(int modo, int amostras) {
        return new AudioTrack.Builder().setPerformanceMode(modo)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(48000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(Math.max(amostras * 4, AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT))).build();
    }

    static void toca(File f) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        AudioTrack t = trilha(AudioTrack.PERFORMANCE_MODE_NONE, 24000); t.play();
        for (int i = 44; i < b.length; ) { int n = t.write(b, i, Math.min(9600, b.length - i)); if (n <= 0) throw new IOException("escrita " + n); i += n; }
        t.stop(); Thread.sleep(700); t.release(); diz("tocado");
    }

    /** Silencio como um jogo tocaria: o Android deu o caminho rapido? Quanto demora ate sair? */
    static void atraso() throws Exception {
        AudioTrack t = trilha(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY, 0); short[] z = new short[960]; t.play();
        AudioTimestamp ts = new AudioTimestamp(); long escritos = 0; List<Double> ms = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            escritos += t.write(z, 0, z.length) / 2;
            if (i > 100 && t.getTimestamp(ts)) ms.add((escritos - ts.framePosition) / 48.0 - (System.nanoTime() - ts.nanoTime) / 1e6);
        }
        Collections.sort(ms);
        diz("caminho_rapido=" + (t.getPerformanceMode() == AudioTrack.PERFORMANCE_MODE_LOW_LATENCY ? "sim" : "NAO")
                + " buffer=" + t.getBufferSizeInFrames() + " atraso_ms=" + (ms.isEmpty() ? "?" : String.format(Locale.US, "%.1f", ms.get(ms.size() / 2))));
        t.release();
    }

    static void teste() {
        Cfg c = le(Arrays.asList("# x", "motor simples", "alto 100:-6 400:0 # y", ""));
        certo(!c.fino && c.fone == null); certo(ganho(c.alto, 50) == -6 && ganho(c.alto, 9000) == 0 && Math.abs(ganho(c.alto, 200) + 3) < 1e-9);
        for (String ruim : new String[]{"alto 100:3", "alto 5:-1", "alto 100", "outro 1", "motor x"}) { boolean caiu = false; try { le(Arrays.asList(ruim)); } catch (RuntimeException e) { caiu = true; } certo(caiu); }
        certo(Math.abs(corte(0) - 60) < 1e-9 && Math.abs(corte(FAIXAS) - 20000) < 1e-6);
        System.out.println("teste ok");
    }
    static void certo(boolean b) { if (!b) throw new AssertionError(); }

    public static void main(String[] a) throws Exception {
        switch (a.length > 0 ? a[0] : "") {
            case "roda": roda(new File(a[1])); break;
            case "toca": contexto(); toca(new File(a[1])); break;
            case "atraso": contexto(); atraso(); break;
            case "teste": teste(); for (int i = 1; i < a.length; i++) { Cfg c = le(Files.readAllLines(Paths.get(a[i]))); certo(c.alto != null); System.out.println(a[i] + " ok"); } return;
            default: System.out.println("roda som.cfg | toca arquivo.wav | atraso | teste");
        }
        System.exit(0);
    }
}
