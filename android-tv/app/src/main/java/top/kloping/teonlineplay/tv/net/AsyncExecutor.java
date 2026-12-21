package top.kloping.teonlineplay.tv.net;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 协议层统一异步执行器：固定 2 个后台线程执行网络任务，结果/异常切回主线程回调。
 */
public final class AsyncExecutor {

    /** 后台任务 */
    public interface Job<T> {
        T run() throws ApiException;
    }

    /** 主线程回调 */
    public interface Callback<T> {
        void onSuccess(T result);

        void onError(ApiException error);
    }

    private final ExecutorService pool;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger threadSeq = new AtomicInteger(1);

    public AsyncExecutor() {
        pool = Executors.newFixedThreadPool(2, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "tv-api-" + threadSeq.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        });
    }

    public <T> void execute(final Job<T> job, final Callback<T> callback) {
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final T result = job.run();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onSuccess(result);
                        }
                    });
                } catch (final ApiException e) {
                    postError(callback, e);
                } catch (RuntimeException e) {
                    postError(callback, new ApiException(ApiException.Type.UNKNOWN, "操作失败，请重试"));
                }
            }
        });
    }

    private <T> void postError(final Callback<T> callback, final ApiException error) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                callback.onError(error);
            }
        });
    }
}
