import com.android.apksig.ApkSigner;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;

public class Sign {
    public static void main(String[] a) throws Exception {
        String in = a[0], out = a[1], ks = a[2], pass = a[3], alias = a[4];
        KeyStore k = KeyStore.getInstance("PKCS12");
        try (FileInputStream fi = new FileInputStream(ks)) { k.load(fi, pass.toCharArray()); }
        PrivateKey pk = (PrivateKey) k.getKey(alias, pass.toCharArray());
        X509Certificate cert = (X509Certificate) k.getCertificate(alias);
        ApkSigner.SignerConfig sc = new ApkSigner.SignerConfig.Builder("feiyi", pk,
                Collections.singletonList(cert)).build();
        new ApkSigner.Builder(Collections.singletonList(sc))
            .setInputApk(new File(in)).setOutputApk(new File(out))
            .setV1SigningEnabled(false).setV2SigningEnabled(true)
            .setMinSdkVersion(26).build().sign();
        System.out.println("signed -> " + out);
    }
}
