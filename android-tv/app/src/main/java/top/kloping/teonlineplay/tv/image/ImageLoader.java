package top.kloping.teonlineplay.tv.image;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import top.kloping.teonlineplay.tv.R;

/**
 * 轻量图片加载器：
 * <ul>
 *   <li>2 线程后台下载/解码，主线程回填；</li>
 *   <li>同 URL 并发请求合并，完成后统一分发；</li>
 *   <li>内存 LruCache：上限 min(maxMemory/16, 16MB)；</li>
 *   <li>磁盘缓存：filesDir/img-cache，上限 50MB，超限按最后修改时间淘汰到 40MB；</li>
 *   <li>先读 bounds 再按目标控件尺寸计算 inSampleSize；捕获 OutOfMemoryError 降级。</li>
 * </ul>
 * 通过 {@link ImageView#setTag(int, Object)} 携带当前 URL，复用中的 View 若 URL 已变化则丢弃旧图。
 */
public final class ImageLoader {

    private static final String TAG = "ImageLoader";
    private static final long DISK_MAX_BYTES = 50L * 1024 * 1024;
    private static final long DISK_TRIM_BYTES = 40L * 1024 * 1024;
    private static final int MAX_DOWNLOAD_BYTES = 5 * 1024 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 15_000;

    private static volatile ImageLoader instance;

    private final Context appContext;
    private final ExecutorService pool;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> memory;
    private final File diskDir;
    private final Drawable placeholder;
    private final Drawable failed;
    private final Object pendingLock = new Object();
    private final Map<String, List<Request>> pending = new HashMap<>();

    public static ImageLoader get(Context context) {
        if (instance == null) {
            synchronized (ImageLoader.class) {
                if (instance == null) {
                    instance = new ImageLoader(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private ImageLoader(Context context) {
        this.appContext = context;
        final AtomicInteger seq = new AtomicInteger(1);
        this.pool = Executors.newFixedThreadPool(2, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "tv-image-" + seq.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        });
        int maxKb = (int) Math.min(Runtime.getRuntime().maxMemory() / 1024L / 16L, 16L * 1024L);
        this.memory = new LruCache<String, Bitmap>(Math.max(1024, maxKb)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value == null ? 0 : value.getByteCount() / 1024;
            }
        };
        this.diskDir = new File(context.getFilesDir(), "img-cache");
        this.placeholder = new ColorDrawable(0xFF1B222C);
        this.failed = new ColorDrawable(0xFF141920);
    }

    /** 绑定到 ImageView；target 尺寸取控件 LayoutParams，缺失时用默认 160x220dp。 */
    public void load(String url, ImageView view) {
        if (view == null) {
            return;
        }
        if (url == null || url.trim().isEmpty()) {
            view.setTag(R.id.image_tag, null);
            view.setImageDrawable(null);
            return;
        }
        final String key = url.trim();
        view.setTag(R.id.image_tag, key);
        Bitmap cached = memory.get(key);
        if (cached != null && !cached.isRecycled()) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageDrawable(placeholder);

        int targetW = 0;
        int targetH = 0;
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp != null) {
            if (lp.width > 0) {
                targetW = lp.width;
            }
            if (lp.height > 0) {
                targetH = lp.height;
            }
        }
        if (targetW <= 0) {
            targetW = dp(160);
        }
        if (targetH <= 0) {
            targetH = dp(220);
        }

        final Request request = new Request(key, view, targetW, targetH);
        boolean owner = false;
        synchronized (pendingLock) {
            List<Request> list = pending.get(key);
            if (list == null) {
                list = new ArrayList<>();
                pending.put(key, list);
                owner = true;
            }
            list.add(request);
        }
        if (owner) {
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    Bitmap bitmap = fetchWithFallback(key);
                    final Bitmap result = bitmap;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            deliver(key, result);
                        }
                    });
                }
            });
        }
    }

    /** 清除内存缓存（由 Activity onTrimMemory 调用）。 */
    public void clearMemory() {
        try {
            memory.evictAll();
        } catch (Exception ignored) {
            // ignore
        }
    }

    /** 后台任务：OOM 时清空内存缓存并降采样重试一次。 */
    private Bitmap fetchWithFallback(String url) {
        int[] target = maxTarget(url);
        try {
            return loadBitmap(url, target[0], target[1]);
        } catch (OutOfMemoryError oom) {
            memory.evictAll();
            try {
                return loadBitmap(url, Math.max(dp(80), target[0] / 2), Math.max(dp(110), target[1] / 2));
            } catch (Throwable ignored) {
                return null;
            }
        } catch (Throwable t) {
            Log.w(TAG, "load failed: " + t.getClass().getSimpleName());
            return null;
        }
    }

    private int[] maxTarget(String key) {
        synchronized (pendingLock) {
            List<Request> list = pending.get(key);
            if (list == null || list.isEmpty()) {
                return new int[]{dp(160), dp(220)};
            }
            int maxW = 0;
            int maxH = 0;
            for (Request r : list) {
                if (r.targetW > maxW) {
                    maxW = r.targetW;
                }
                if (r.targetH > maxH) {
                    maxH = r.targetH;
                }
            }
            return new int[]{Math.max(1, maxW), Math.max(1, maxH)};
        }
    }

    private void deliver(String key, Bitmap bitmap) {
        List<Request> requests;
        synchronized (pendingLock) {
            requests = pending.remove(key);
        }
        if (bitmap != null && !bitmap.isRecycled()) {
            try {
                memory.put(key, bitmap);
            } catch (Exception ignored) {
                // ignore
            }
        }
        if (requests == null) {
            return;
        }
        for (Request request : requests) {
            ImageView view = request.view;
            if (view == null) {
                continue;
            }
            Object tag = view.getTag(R.id.image_tag);
            if (!key.equals(tag)) {
                continue;
            }
            if (bitmap != null) {
                view.setImageBitmap(bitmap);
            } else {
                view.setImageDrawable(failed);
            }
        }
    }

    private Bitmap loadBitmap(String url, int targetW, int targetH) {
        File file = diskFile(url);
        if (file.exists() && file.length() > 0) {
            Bitmap cached = decodeFile(file, targetW, targetH);
            if (cached != null) {
                return cached;
            }
            // 缓存损坏，删除后重新下载
            if (!file.delete()) {
                Log.w(TAG, "stale cache file delete failed");
            }
        }
        byte[] data = download(url);
        if (data == null || data.length == 0) {
            return null;
        }
        File tmp = new File(diskDir, file.getName() + ".tmp");
        try {
            if (!diskDir.exists() && !diskDir.mkdirs()) {
                // 目录无法创建时直接从内存字节解码
                return decodeBytes(data, targetW, targetH);
            }
            writeFile(tmp, data);
            if (file.exists() && !file.delete()) {
                // ignore; rename will overwrite on most file systems
            }
            if (!tmp.renameTo(file)) {
                writeFile(file, data);
                if (tmp.exists() && !tmp.delete()) {
                    Log.w(TAG, "tmp cleanup failed");
                }
            }
            trimDiskCache();
            return decodeFile(file, targetW, targetH);
        } catch (IOException e) {
            Log.w(TAG, "cache write failed: " + e.getClass().getSimpleName());
            return decodeBytes(data, targetW, targetH);
        } finally {
            if (tmp.exists() && tmp.length() > 0 && !tmp.equals(file) && file.exists() && file.length() > 0) {
                // 临时文件已合并，清理残留（失败不影响功能）
                if (!tmp.delete()) {
                    // ignore
                }
            }
        }
    }

    private byte[] download(String url) {
        HttpURLConnection connection = null;
        InputStream in = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("Accept", "image/*");
            connection.setRequestProperty("User-Agent", "okhttp/4.11.0");
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                return null;
            }
            int contentLength = connection.getContentLength();
            if (contentLength > MAX_DOWNLOAD_BYTES) {
                return null;
            }
            in = connection.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                    contentLength > 0 ? contentLength : 16 * 1024);
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > MAX_DOWNLOAD_BYTES) {
                    return null;
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                    // ignore
                }
            }
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private Bitmap decodeFile(File file, int targetW, int targetH) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, targetW, targetH);
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private Bitmap decodeBytes(byte[] data, int targetW, int targetH) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, targetW, targetH);
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(data, 0, data.length, options);
    }

    /** 计算 2 的幂次采样率：保证解码结果的宽度/高度都尽量接近但不低于目标尺寸。 */
    static int computeSampleSize(int outW, int outH, int targetW, int targetH) {
        int sample = 1;
        int tw = Math.max(1, targetW);
        int th = Math.max(1, targetH);
        while ((outW / (sample * 2)) >= tw && (outH / (sample * 2)) >= th) {
            sample *= 2;
        }
        return sample;
    }

    private File diskFile(String url) {
        return new File(diskDir, sha1(url) + ".img");
    }

    private void writeFile(File target, byte[] data) throws IOException {
        if (!diskDir.exists()) {
            // noinspection ResultOfMethodCallIgnored
            diskDir.mkdirs();
        }
        FileOutputStream out = new FileOutputStream(target);
        try {
            out.write(data);
            out.flush();
        } finally {
            try {
                out.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    /** 超过 50MB 时按最后修改时间删除最旧文件，直到降到 40MB 以下。 */
    private synchronized void trimDiskCache() {
        try {
            File[] files = diskDir.listFiles();
            if (files == null || files.length == 0) {
                return;
            }
            long total = 0;
            for (File f : files) {
                if (f.isFile()) {
                    total += f.length();
                }
            }
            if (total <= DISK_MAX_BYTES) {
                return;
            }
            Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    long diff = a.lastModified() - b.lastModified();
                    return diff < 0 ? -1 : (diff > 0 ? 1 : 0);
                }
            });
            for (File f : files) {
                if (total <= DISK_TRIM_BYTES) {
                    break;
                }
                if (f.isFile()) {
                    long len = f.length();
                    if (f.delete()) {
                        total -= len;
                    }
                }
            }
        } catch (Exception ignored) {
            // 清理失败不影响加载
        }
    }

    private static String sha1(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(text.getBytes("UTF-8"));
            char[] hex = "0123456789abcdef".toCharArray();
            char[] out = new char[hash.length * 2];
            for (int i = 0; i < hash.length; i++) {
                int v = hash[i] & 0xFF;
                out[i * 2] = hex[v >>> 4];
                out[i * 2 + 1] = hex[v & 0x0F];
            }
            return new String(out);
        } catch (Exception e) {
            return String.valueOf(text.hashCode());
        }
    }

    private int dp(int value) {
        return (int) (value * appContext.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static final class Request {
        final String url;
        final ImageView view;
        final int targetW;
        final int targetH;

        Request(String url, ImageView view, int targetW, int targetH) {
            this.url = url;
            this.view = view;
            this.targetW = targetW;
            this.targetH = targetH;
        }
    }
}
