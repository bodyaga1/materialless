package app.exteraless.badges;

import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

/** ECDSA P-256 + SHA-256: есть на всех версиях Android, внешние библиотеки не нужны. */
public final class BadgesCrypto {

    private BadgesCrypto() {
    }

    /** @return {publicKeyBase64 (X.509), privateKeyBase64 (PKCS#8)} */
    public static String[] generateKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair = generator.generateKeyPair();
        return new String[]{
                Base64.encodeToString(pair.getPublic().getEncoded(), Base64.NO_WRAP),
                Base64.encodeToString(pair.getPrivate().getEncoded(), Base64.NO_WRAP)
        };
    }

    /** Публичный ключ по приватному не вычислить без BouncyCastle, поэтому импорт просит оба ключа. */
    public static String sign(String privateKeyB64, String message) throws Exception {
        PrivateKey key = KeyFactory.getInstance("EC")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.decode(privateKeyB64.trim(), Base64.DEFAULT)));
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(key);
        signature.update(message.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(signature.sign(), Base64.NO_WRAP);
    }

    public static boolean verify(String publicKeyB64, String message, String signatureB64) {
        if (publicKeyB64 == null || publicKeyB64.trim().isEmpty() || signatureB64 == null) {
            return false;
        }
        try {
            PublicKey key = KeyFactory.getInstance("EC")
                    .generatePublic(new X509EncodedKeySpec(Base64.decode(publicKeyB64.trim(), Base64.DEFAULT)));
            Signature signature = Signature.getInstance("SHA256withECDSA");
            signature.initVerify(key);
            signature.update(message.getBytes(StandardCharsets.UTF_8));
            return signature.verify(Base64.decode(signatureB64, Base64.DEFAULT));
        } catch (Throwable t) {
            return false;
        }
    }
}
