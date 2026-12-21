package top.kloping.teonlineplay.tv.ui;

import android.app.Activity;
import android.content.ComponentCallbacks2;

import top.kloping.teonlineplay.tv.image.ImageLoader;

/** 所有页面的基类：统一在系统内存紧张/退到后台时释放图片内存缓存。 */
public class BaseActivity extends Activity {

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            ImageLoader.get(this).clearMemory();
        }
    }
}
