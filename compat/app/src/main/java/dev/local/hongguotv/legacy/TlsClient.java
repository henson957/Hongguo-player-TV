// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import okhttp3.ConnectionSpec;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.TlsVersion;
import okio.ByteString;
import org.conscrypt.Conscrypt;

final class TlsClient {
    static OkHttpClient create(InputStream roots) throws Exception {
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        installRoots(roots, store, CertificateFactory.getInstance("X.509"));
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(store);
        X509TrustManager manager = null;
        for (TrustManager candidate : factory.getTrustManagers()) {
            if (candidate instanceof X509TrustManager) manager = (X509TrustManager) candidate;
        }
        if (manager == null) throw new IOException("无法初始化证书验证");

        SSLContext tls = SSLContext.getInstance("TLS", Conscrypt.newProvider());
        tls.init(null, new TrustManager[] {manager}, null);
        ConnectionSpec spec = new ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
            .tlsVersions(TlsVersion.TLS_1_2).build();
        // OkHttp passes the hostname to createSocket. Conscrypt keeps it for SNI, including
        // on Android versions where the factory returns a platform-compatible socket adapter.
        return new OkHttpClient.Builder()
            .sslSocketFactory(tls.getSocketFactory(), manager)
            .connectionSpecs(Collections.singletonList(spec))
            .protocols(Collections.singletonList(Protocol.HTTP_1_1))
            .followSslRedirects(false)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(24, TimeUnit.SECONDS)
            .build();
    }

    static int installRoots(InputStream roots, KeyStore store, CertificateFactory certificates) throws Exception {
        // The bundle has headings and comments between certificates. Decode each PEM block
        // before passing it to the platform's X.509 parser, which can expect bare DER.
        BufferedReader reader = new BufferedReader(new InputStreamReader(roots, "US-ASCII"));
        StringBuilder encoded = null;
        int installed = 0;
        int skipped = 0;
        for (String line; (line = reader.readLine()) != null; ) {
            line = line.trim();
            if ("-----BEGIN CERTIFICATE-----".equals(line)) {
                encoded = new StringBuilder();
            } else if (encoded != null && "-----END CERTIFICATE-----".equals(line)) {
                ByteString der = ByteString.decodeBase64(encoded.toString());
                encoded = null;
                if (der == null || der.size() == 0) { skipped++; continue; }
                Certificate certificate;
                try { certificate = certificates.generateCertificate(new ByteArrayInputStream(der.toByteArray())); }
                catch (CertificateException unsupported) { skipped++; continue; }
                store.setCertificateEntry("root-" + installed++, certificate);
            } else if (encoded != null) {
                encoded.append(line);
            }
        }
        if (installed == 0) throw new IOException("证书包没有可读取的根证书（无法解析 " + skipped + " 张）");
        return installed;
    }
}
