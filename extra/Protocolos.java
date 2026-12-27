package com.meu.jarvis;

import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import org.json.JSONObject;

import java.util.Calendar;

/** Os "protocolos": várias ações com um pedido só. */
final class Protocolos {
    static volatile long armaduraEm, festaAte;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Object MARCA = new Object();
    private static ToneGenerator sirene;
    private static SensorManager sensores;
    private static SensorEventListener vigia;
    private static int series, totalSeries, descanso;

    private static void depois(long ms, Runnable r) {
        H.postAtTime(r, MARCA, SystemClock.uptimeMillis() + ms);
    }

    static void lanterna(Context c, boolean ligar) {
        try {
            CameraManager cam = c.getSystemService(CameraManager.class);
            for (String id : cam.getCameraIdList()) {
                if (Boolean.TRUE.equals(cam.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    cam.setTorchMode(id, ligar);
                    return;
                }
            }
        } catch (Exception ignorado) {
            // a câmera pode estar em uso
        }
    }

    /** Interrompe alarme, festa, guardião e treino. */
    static void parar(Context c) {
        H.removeCallbacksAndMessages(MARCA);
        boolean piscava = sirene != null || festaAte > 0;
        if (sirene != null) {
            sirene.release();
            sirene = null;
        }
        if (vigia != null) {
            sensores.unregisterListener(vigia);
            vigia = null;
        }
        festaAte = 0;
        if (piscava) lanterna(c, false);
    }

    private static void piscar(Context c, int vezes) {
        for (int i = 0; i <= vezes; i++) {
            boolean acesa = i % 2 == 0 && i < vezes;
            depois(i * 500L, () -> lanterna(c, acesa));
        }
    }

    private static void alarmar(Context c, int segundos) {
        AudioManager som = c.getSystemService(AudioManager.class);
        som.setStreamVolume(AudioManager.STREAM_ALARM,
                som.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
        if (sirene == null) sirene = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
        for (int i = 0; i < segundos; i++) {
            depois(i * 1000L, () -> {
                if (sirene != null) sirene.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 800);
            });
        }
        piscar(c, segundos * 2);
        depois(segundos * 1000L + 200, () -> {
            if (sirene != null) {
                sirene.release();
                sirene = null;
            }
        });
    }

    private static void guardar(JarvisService s) {
        sensores = s.getSystemService(SensorManager.class);
        final long armaEm = SystemClock.uptimeMillis() + 6000;
        vigia = new SensorEventListener() {
            float[] base;

            @Override
            public void onSensorChanged(SensorEvent e) {
                if (SystemClock.uptimeMillis() < armaEm) return;
                if (base == null) {
                    base = e.values.clone();
                    return;
                }
                double mudou = Math.sqrt(Math.pow(e.values[0] - base[0], 2)
                        + Math.pow(e.values[1] - base[1], 2)
                        + Math.pow(e.values[2] - base[2], 2));
                if (mudou > 1.8) {
                    sensores.unregisterListener(this);
                    vigia = null;
                    alarmar(s, 20);
                    s.anunciar("Alerta! Alguém mexeu no celular do senhor.");
                }
            }

            @Override
            public void onAccuracyChanged(Sensor sensor, int a) { }
        };
        sensores.registerListener(vigia,
                sensores.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                SensorManager.SENSOR_DELAY_UI, H);
    }

    private static String lua() {
        double dias = (System.currentTimeMillis() - 947182440000L) / 86400000.0;
        double fase = (dias % 29.530588853) / 29.530588853;
        String[] nomes = {"nova", "crescente", "em quarto crescente", "gibosa crescente",
                "cheia", "gibosa minguante", "em quarto minguante", "minguante"};
        return "A Lua está " + nomes[(int) Math.floor(fase * 8 + 0.5) % 8] + ", com "
                + Math.round((1 - Math.cos(2 * Math.PI * fase)) * 50)
                + " por cento iluminada.";
    }

    private static void mostrarTela(JarvisService s) {
        if (Settings.canDrawOverlays(s)) {
            s.startActivity(new Intent(s, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
    }

    private static String cidade(JarvisService s, JSONObject a) {
        String nova = a.optString("cidade", "");
        if (!nova.isEmpty()) {
            s.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
                    .edit().putString("cidade", nova).apply();
            return nova;
        }
        return s.getSharedPreferences("jarvis", Context.MODE_PRIVATE).getString("cidade", "");
    }

    /** Roda em uma linha de execução de fundo (pode usar a internet). */
    static String executar(JarvisService s, JSONObject a) throws Exception {
        String nome = a.getString("nome");
        String cidade = cidade(s, a);
        switch (nome) {
            case "boa_noite": {
                parar(s);
                s.controlarMusica("pausar");
                lanterna(s, false);
                AudioManager som = s.getSystemService(AudioManager.class);
                som.setStreamVolume(AudioManager.STREAM_MUSIC,
                        som.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 5, 0);
                String alarme = "";
                if (a.has("hora")) {
                    alarme = " " + s.executar(new JSONObject().put("name", "criar_alarme")
                            .put("args", new JSONObject().put("hora", a.getInt("hora"))
                                    .put("minuto", a.optInt("minuto", 0))));
                }
                return "Protocolo boa noite concluído." + alarme + " Durma bem, senhor.";
            }
            case "bom_dia": {
                Calendar agora = Calendar.getInstance();
                String clima = cidade.isEmpty()
                        ? "Diga a sua cidade para eu incluir o clima." : s.clima(cidade);
                H.postDelayed(() -> s.controlarMusica("continuar"), 12000);
                return String.format("Bom dia, senhor. São %d e %02d. %s Bateria em %d por cento.",
                        agora.get(Calendar.HOUR_OF_DAY), agora.get(Calendar.MINUTE),
                        clima, s.bateria());
            }
            case "cade_voce":
                H.post(() -> alarmar(s, 15));
                return "Estou aqui, senhor! Toque na tela do aplicativo para silenciar.";
            case "festa":
                H.post(() -> {
                    parar(s);
                    festaAte = SystemClock.uptimeMillis() + 30000;
                    piscar(s, 60);
                    s.controlarMusica("continuar");
                    mostrarTela(s);
                });
                return "Protocolo festa iniciado.";
            case "guardiao":
                H.post(() -> {
                    parar(s);
                    guardar(s);
                });
                return "Modo guardião ativado. Deixe o celular parado, senhor.";
            case "treino":
                parar(s);
                series = 0;
                totalSeries = Math.max(1, a.optInt("series", 3));
                descanso = Math.max(10, a.optInt("descanso", 60));
                s.controlarMusica("continuar");
                return "Treino de " + totalSeries + " séries, com " + descanso
                        + " segundos de descanso. Avise quando terminar cada série.";
            case "serie_feita":
                if (totalSeries == 0) return "Nenhum treino iniciado, senhor.";
                series++;
                if (series >= totalSeries) {
                    totalSeries = 0;
                    return "Última série concluída. Excelente trabalho, senhor.";
                }
                depois((descanso + 4) * 1000L, () -> s.anunciar(
                        "Descanso encerrado. Vamos para a série " + (series + 1) + "."));
                return "Série " + series + " de " + totalSeries + " feita. Descanse.";
            case "stark":
                armaduraEm = SystemClock.uptimeMillis() + 1500;
                H.post(() -> mostrarTela(s));
                s.efeitoSonoro(true);
                return "Protocolo Stark iniciado. Montando armadura, senhor.";
            case "ceu":
                return lua() + (cidade.isEmpty() ? "" : " " + s.clima(cidade));
            case "parar":
                H.post(() -> parar(s));
                return "Protocolo encerrado, senhor.";
            default:
                return "Não conheço esse protocolo, senhor.";
        }
    }
}
