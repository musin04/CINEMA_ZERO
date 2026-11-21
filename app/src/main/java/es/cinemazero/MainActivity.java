package es.cinemazero;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Bitmap;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int REQUEST_VIDEO = 1001;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService fileCopy = Executors.newSingleThreadExecutor();
    private EditText urlInput;
    private TextView statusText, linkText, chosenText;
    private Button copyButton, browseButton;
    private ImageView qrView;
    private String qrUrl;
    private volatile boolean importing;
    private String localPath;
    private String localTitle;
    private String currentRoomUrl;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Sharing runs in a foreground service; keeping the display awake wastes battery.
        createUi();
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 110);
        }
    }

    private int dp(float number) { return Math.round(number * getResources().getDisplayMetrics().density); }
    private TextView text(String content, int size, int color) {
        TextView v = new TextView(this);
        v.setText(content); v.setTextSize(size); v.setTextColor(color);
        v.setPadding(0, dp(5), 0, dp(5));
        return v;
    }
    private Button button(String title) {
        Button b = new Button(this); b.setText(title); b.setAllCaps(false);
        return b;
    }
    private void createUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(9, 16, 30));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(28), dp(18), dp(32));
        scroll.addView(body); setContentView(scroll);

        TextView label = text("CINEMA ZERO", 27, Color.rgb(104, 239, 185));
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD); body.addView(label);
        body.addView(text("Ver vídeos juntos sin que los invitados tengan Internet", 15, Color.WHITE));
        body.addView(text("1. Selecciona un MP4 del móvil o pega una URL HTTPS directa a un MP4.", 14, 0xffaec2db));

        chosenText = text("Ningún archivo seleccionado", 14, Color.WHITE);
        body.addView(chosenText);
        browseButton = button("Seleccionar MP4 del móvil");
        browseButton.setOnClickListener(v -> chooseVideo()); body.addView(browseButton);
        Button demoButton = button("▶ Probar vídeo de demostración (sin Internet)");
        demoButton.setOnClickListener(v -> loadDemo());
        body.addView(demoButton);

        urlInput = new EditText(this);
        urlInput.setSingleLine(false); urlInput.setMinLines(2); urlInput.setMaxLines(3);
        urlInput.setTextColor(Color.WHITE); urlInput.setHintTextColor(0xff8298b4);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setHint("O enlace directo: https://ejemplo.com/video.mp4");
        urlInput.setText(getSharedPreferences("form", MODE_PRIVATE).getString("url", ""));
        body.addView(urlInput);

        body.addView(text("2. Activa el punto de acceso Wi-Fi del móvil (o usa una misma red Wi-Fi).", 14, 0xffaec2db));
        Button hotspot = button("Abrir ajustes de punto de acceso");
        hotspot.setOnClickListener(v -> {
            try { startActivity(new Intent("android.settings.TETHER_SETTINGS")); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); }
        });
        body.addView(hotspot);

        body.addView(text("3. Inicia la sala y comparte su dirección con tu familia.", 14, 0xffaec2db));
        Button start = button("▶ Iniciar sala");
        start.setOnClickListener(v -> startRoom()); body.addView(start);
        Button stop = button("■ Detener sala");
        stop.setOnClickListener(v -> {
            Intent command = new Intent(this, ShareService.class).setAction(ShareService.ACTION_STOP);
            startService(command);
        });
        body.addView(stop);
        statusText = text("Estado: detenido", 16, 0xff7de7b7);
        statusText.setTypeface(Typeface.DEFAULT, Typeface.BOLD); body.addView(statusText);
        linkText = text("Enlace: no disponible", 15, Color.WHITE);
        linkText.setTextIsSelectable(true); body.addView(linkText);
        qrView = new ImageView(this);
        qrView.setVisibility(View.GONE);
        LinearLayout.LayoutParams qrLayout = new LinearLayout.LayoutParams(dp(220), dp(220));
        qrLayout.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(qrView, qrLayout);
        copyButton = button("Copiar enlace privado");
        copyButton.setEnabled(false);
        copyButton.setOnClickListener(v -> {
            if (currentRoomUrl != null) {
                ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newPlainText("Sala CINEMA ZERO", currentRoomUrl));
                Toast.makeText(this, "Enlace copiado", Toast.LENGTH_SHORT).show();
            }
        });
        body.addView(copyButton);
        Button shareButton = button("Compartir invitación");
        shareButton.setOnClickListener(v -> {
            if (currentRoomUrl == null) {
                Toast.makeText(this, "Inicia la sala primero", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT,
                "Únete a mi sala CINEMA ZERO desde la misma red Wi-Fi:\n" + currentRoomUrl);
            startActivity(Intent.createChooser(send, "Compartir acceso privado"));
        });
        body.addView(shareButton);
        Button open = button("Ver sala desde este móvil");
        open.setOnClickListener(v -> {
            if (currentRoomUrl == null) { Toast.makeText(this, "Inicia la sala primero", Toast.LENGTH_SHORT).show(); return; }
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(currentRoomUrl)));
        }); body.addView(open);
        body.addView(text("El otro móvil abre el enlace en Chrome. No hace falta instalar esta APK en él. Puede que Android muestre «Wi-Fi sin Internet»: debe mantener la conexión local.", 13, 0xffa6b6ce));
        body.addView(text("Prototipo experimental · Para MP4 con H.264/AAC · Sin Netflix, YouTube ni DRM · Solo Wi-Fi de confianza", 12, 0xff8799ae));
    }

    private void loadDemo() {
        if (importing) return;
        importing = true;
        browseButton.setEnabled(false);
        chosenText.setText("Preparando vídeo de prueba...");
        fileCopy.execute(() -> {
            File target = new File(getCacheDir(),
                "cinema-video-demo-" + android.os.SystemClock.elapsedRealtime() + ".mp4");
            try (InputStream source = getAssets().open("prueba-cinema-zero.mp4");
                 OutputStream dest = new BufferedOutputStream(new FileOutputStream(target))) {
                byte[] data = new byte[32768];
                int n;
                while ((n = source.read(data)) != -1) dest.write(data, 0, n);
                localPath = target.getAbsolutePath();
                localTitle = "Demostración CINEMA ZERO";
                ui.post(() -> {
                    urlInput.setText("");
                    chosenText.setText("✓ Vídeo de prueba listo. Pulsa Iniciar sala.");
                    importing = false;
                    browseButton.setEnabled(true);
                });
            } catch (Exception e) {
                target.delete();
                ui.post(() -> {
                    chosenText.setText("No se pudo cargar la demostración: " + e.getMessage());
                    importing = false;
                    browseButton.setEnabled(true);
                });
            }
        });
    }

    private void chooseVideo() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("video/*");
        startActivityForResult(i, REQUEST_VIDEO);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_VIDEO || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (importing) return;
        Uri uri = data.getData();
        String fileName = "video.mp4";
        long lengthHint = -1;
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex >= 0 && cursor.getString(nameIndex) != null) fileName = cursor.getString(nameIndex);
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) lengthHint = cursor.getLong(sizeIndex);
            }
        } catch (Exception ignored) {}
        String mime = getContentResolver().getType(uri);
        if (!(fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".mp4") || "video/mp4".equals(mime))) {
            chosenText.setText("Selecciona un archivo MP4. Otros formatos no están garantizados."); return;
        }
        final String pickedTitle = fileName;
        final long expected = lengthHint;
        importing = true;
        browseButton.setEnabled(false);
        chosenText.setText("Importando " + pickedTitle + "…");
        fileCopy.execute(() -> {
            File target = new File(getCacheDir(), "cinema-video-" + System.currentTimeMillis() + ".mp4");
            try {
                if (expected > 1_500_000_000L) throw new IOException("Archivo superior a 1,5 GB");
                try (InputStream source = getContentResolver().openInputStream(uri);
                     OutputStream dest = new BufferedOutputStream(new FileOutputStream(target))) {
                    if (source == null) throw new IOException("No se pudo leer el vídeo");
                    byte[] block = new byte[128 * 1024];
                    int amount; long total = 0;
                    while ((amount = source.read(block)) != -1) {
                        total += amount;
                        if (total > 1_500_000_000L) throw new IOException("El vídeo supera el límite de 1,5 GB");
                        dest.write(block, 0, amount);
                    }
                    if (total == 0) throw new IOException("Archivo vacío");
                }
                localPath = target.getAbsolutePath();
                localTitle = pickedTitle;
                ui.post(() -> {
                    urlInput.setText("");
                    chosenText.setText("✓ MP4 cargado: " + pickedTitle);
                    importing = false; browseButton.setEnabled(true);
                });
            } catch (Exception e) {
                target.delete();
                ui.post(() -> {
                    chosenText.setText("Error al importar: " + e.getMessage());
                    importing = false; browseButton.setEnabled(true);
                });
            }
        });
    }
    private void startRoom() {
        if (importing) { Toast.makeText(this, "Termina la importación primero", Toast.LENGTH_SHORT).show(); return; }
        String raw = urlInput.getText().toString().trim();
        String kind, path, title;
        if (!raw.isEmpty()) {
            if (!raw.startsWith("https://")) { statusText.setText("Usa una URL directa HTTPS válida."); return; }
            kind = "url"; path = raw; title = "Vídeo compartido";
        } else if (localPath != null && new File(localPath).isFile()) {
            kind = "file"; path = localPath; title = localTitle;
        } else {
            statusText.setText("Selecciona primero un MP4 o pega una URL directa."); return;
        }
        getSharedPreferences("form", MODE_PRIVATE).edit().putString("url", raw).apply();
        Intent command = new Intent(this, ShareService.class).setAction(ShareService.ACTION_START)
            .putExtra(ShareService.EXTRA_KIND, kind)
            .putExtra(ShareService.EXTRA_PATH, path)
            .putExtra(ShareService.EXTRA_TITLE, title);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(command);
            else startService(command);
            statusText.setText("Estado: iniciando…");
        } catch (Exception e) { statusText.setText("No se pudo iniciar: " + e.getMessage()); }
    }
    private final Runnable ticker = new Runnable() {
        @Override public void run() { updateStatus(); ui.postDelayed(this, 1000); }
    };
    private void updateStatus() {
        String status = getSharedPreferences("session", MODE_PRIVATE).getString("status", "DETENIDO");
        String token = getSharedPreferences("session", MODE_PRIVATE).getString("token", "");
        statusText.setText("Estado: " + status);
        String localIp = NetAddresses.localAddress();
        currentRoomUrl = token.isEmpty() || localIp == null ? null :
            "http://" + localIp + ":8765/room/" + token;
        linkText.setText(currentRoomUrl == null ?
            "Sin enlace todavía. Comprueba que Wi-Fi/hotspot esté activo." :
            "Dirección privada:\n" + currentRoomUrl);
        copyButton.setEnabled(currentRoomUrl != null);
        if (!java.util.Objects.equals(currentRoomUrl, qrUrl)) {
            qrUrl = currentRoomUrl;
            if (currentRoomUrl == null) qrView.setVisibility(View.GONE);
            else {
                try {
                    BitMatrix matrix = new MultiFormatWriter().encode(currentRoomUrl,
                        BarcodeFormat.QR_CODE, 440, 440);
                    Bitmap bitmap = Bitmap.createBitmap(440, 440, Bitmap.Config.ARGB_8888);
                    for (int y = 0; y < 440; y++) for (int x = 0; x < 440; x++) {
                        bitmap.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
                    }
                    qrView.setImageBitmap(bitmap);
                    qrView.setBackgroundColor(Color.WHITE);
                    qrView.setVisibility(View.VISIBLE);
                } catch (Exception e) { qrView.setVisibility(View.GONE); }
            }
        }
    }
    @Override protected void onResume() { super.onResume(); ui.post(ticker); }
    @Override protected void onPause() { ui.removeCallbacks(ticker); super.onPause(); }
    @Override protected void onDestroy() { fileCopy.shutdownNow(); super.onDestroy(); }
}
