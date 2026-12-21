package top.kloping.teonlineplay.tv.net;

import android.content.Context;
import android.util.Log;

import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;
import okhttp3.TlsVersion;
import top.kloping.teonlineplay.tv.R;

/**
 * HTTPS 兼容配置（Android 4.4 专用）：
 * <ul>
 *   <li>显式启用 TLS 1.2（API 19 默认不启用）；</li>
 *   <li>信任库 = 系统默认信任 + APK 内置根证书/中间证书
 *       （4.4 内置 CA 库较旧，缺少 DigiCert Global Root G2、ISRG Root X1/X2 等新根）；</li>
 *   <li>不信任全部证书、不关闭主机名校验。</li>
 * </ul>
 * 覆盖主机：{@code u.gslock.com}（影视接口）与 {@code uapis.cn}（首页推荐榜单）。
 */
public final class TlsSupport {

    private static final String TAG = "TlsSupport";

    /** 随 APK 打包的证书（res/raw）。根证书用于校验，中间证书作为链不完整时的兜底。 */
    private static final int[] BUNDLED_CERTS = {
            // u.gslock.com：DigiCert Global Root G2 及其下 DV 中间证书
            R.raw.cert_digicert_global_root_g2,
            R.raw.cert_digicert_encryption_everywhere_dv_tls_ca_g2,
            // uapis.cn：Let's Encrypt 新链（ISRG Root X1 交叉签名 X2）
            R.raw.cert_isrg_root_x1,
            R.raw.cert_isrg_root_x2
    };

    private TlsSupport() {
    }

    public static OkHttpClient createClient(Context context) {
        try {
            X509TrustManager trustManager = createTrustManager(context.getApplicationContext());
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new TrustManager[]{trustManager}, null);
            SSLSocketFactory socketFactory = sslContext.getSocketFactory();

            // 明确限定 TLS 1.2（4.4 可协商的版本），防止落到平台未启用的协议上
            ConnectionSpec spec = new ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                    .tlsVersions(TlsVersion.TLS_1_2)
                    .build();

            return new OkHttpClient.Builder()
                    .connectionSpecs(Collections.singletonList(spec))
                    .sslSocketFactory(socketFactory, trustManager)
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .writeTimeout(20, TimeUnit.SECONDS)
                    .callTimeout(30, TimeUnit.SECONDS)
                    // 重试由 ApiClient 业务层控制，避免 OkHttp 自动重试不可控
                    .retryOnConnectionFailure(false)
                    .build();
        } catch (Exception e) {
            throw new IllegalStateException("TLS configuration failed", e);
        }
    }

    private static X509TrustManager createTrustManager(Context context) throws Exception {
        X509TrustManager system = firstTrustManager(systemTrustManagerFactory());
        List<X509Certificate> bundled = loadBundledCertificates(context);
        if (bundled.isEmpty()) {
            return system;
        }
        X509TrustManager local = firstTrustManager(bundledTrustManagerFactory(bundled));
        return new CompositeTrustManager(system, local);
    }

    private static TrustManagerFactory systemTrustManagerFactory() throws Exception {
        TrustManagerFactory factory =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        return factory;
    }

    private static TrustManagerFactory bundledTrustManagerFactory(List<X509Certificate> certs)
            throws Exception {
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);
        for (int i = 0; i < certs.size(); i++) {
            keyStore.setCertificateEntry("bundled_" + i, certs.get(i));
        }
        TrustManagerFactory factory =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(keyStore);
        return factory;
    }

    private static X509TrustManager firstTrustManager(TrustManagerFactory factory) throws Exception {
        for (TrustManager manager : factory.getTrustManagers()) {
            if (manager instanceof X509TrustManager) {
                return (X509TrustManager) manager;
            }
        }
        throw new IllegalStateException("No X509TrustManager available");
    }

    private static List<X509Certificate> loadBundledCertificates(Context context) {
        List<X509Certificate> result = new ArrayList<>();
        CertificateFactory factory;
        try {
            factory = CertificateFactory.getInstance("X.509");
        } catch (Exception e) {
            Log.w(TAG, "X.509 CertificateFactory unavailable", e);
            return result;
        }
        for (int resId : BUNDLED_CERTS) {
            InputStream in = null;
            try {
                in = context.getResources().openRawResource(resId);
                X509Certificate cert = (X509Certificate) factory.generateCertificate(in);
                if (cert != null) {
                    result.add(cert);
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to load bundled certificate", e);
            } finally {
                if (in != null) {
                    try {
                        in.close();
                    } catch (Exception ignored) {
                        // ignore
                    }
                }
            }
        }
        return result;
    }

    /** 先按系统信任库校验，再按内置证书校验；任一通过即信任。 */
    private static final class CompositeTrustManager implements X509TrustManager {

        private final X509TrustManager system;
        private final X509TrustManager bundled;

        CompositeTrustManager(X509TrustManager system, X509TrustManager bundled) {
            this.system = system;
            this.bundled = bundled;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            try {
                system.checkClientTrusted(chain, authType);
            } catch (CertificateException e) {
                bundled.checkClientTrusted(chain, authType);
            }
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            try {
                system.checkServerTrusted(chain, authType);
            } catch (CertificateException e) {
                bundled.checkServerTrusted(chain, authType);
            }
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            X509Certificate[] a = system.getAcceptedIssuers();
            X509Certificate[] b = bundled.getAcceptedIssuers();
            X509Certificate[] all = new X509Certificate[a.length + b.length];
            System.arraycopy(a, 0, all, 0, a.length);
            System.arraycopy(b, 0, all, a.length, b.length);
            return all;
        }
    }
}
