package top.kloping.teonlineplay.tv.player;

import android.net.Uri;

import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.TransferListener;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 透传 DataSource 的包装器：每次读取成功后把字节数累加到 {@link NetworkSpeedMeter}。
 * <p>用于 HLS 的 m3u8 清单与 TS 分片读取（ExoPlayer 内部均通过 DataSource 读取网络）。
 */
final class CountingDataSource implements DataSource {

    private final DataSource delegate;
    private final NetworkSpeedMeter meter;

    CountingDataSource(DataSource delegate, NetworkSpeedMeter meter) {
        this.delegate = delegate;
        this.meter = meter;
    }

    @Override
    public void addTransferListener(TransferListener transferListener) {
        delegate.addTransferListener(transferListener);
    }

    @Override
    public long open(DataSpec dataSpec) throws IOException {
        return delegate.open(dataSpec);
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        int read = delegate.read(buffer, offset, length);
        if (read > 0) {
            meter.addBytes(read);
        }
        return read;
    }

    @Override
    public Uri getUri() {
        return delegate.getUri();
    }

    @Override
    public Map<String, List<String>> getResponseHeaders() {
        return delegate.getResponseHeaders();
    }

    @Override
    public void close() throws IOException {
        delegate.close();
    }

    /** 为每个新请求创建包装后的 DataSource。 */
    static final class Factory implements DataSource.Factory {

        private final DataSource.Factory delegate;
        private final NetworkSpeedMeter meter;

        Factory(DataSource.Factory delegate, NetworkSpeedMeter meter) {
            this.delegate = delegate;
            this.meter = meter;
        }

        @Override
        public DataSource createDataSource() {
            return new CountingDataSource(delegate.createDataSource(), meter);
        }
    }
}
