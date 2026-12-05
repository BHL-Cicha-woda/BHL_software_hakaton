import java.io.File;
import java.math.BigInteger;
import java.nio.file.Files;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Generates the KryKom staff key pair (ECDSA P-256).
 *
 * Usage (JDK 11+, no compilation needed):
 *   java tools/StaffKeyGen.java <PIN> [outDir]
 *
 * Output:
 *   staff_public.key   – raw public key X||Y (64 B). Copy to android/app/src/main/assets/staff_public.key
 *                        and rebuild the app: it is the only key accepted for ALERT / REGISTRY_UPDATE / REVOKE.
 *   staff_key.krykom   – private key encrypted with the PIN (PBKDF2-SHA256 100k + AES-256-GCM).
 *                        Copy only to staff phones; import it in Ustawienia → Tryb Sztab.
 * Format must match android/.../crypto/StaffKeyFile.kt.
 */
public class StaffKeyGen {
    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("Usage: java tools/StaffKeyGen.java <PIN> [outDir]");
            System.exit(1);
        }
        String pin = args[0];
        File out = new File(args.length > 1 ? args[1] : "tools/out");
        out.mkdirs();

        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = g.generateKeyPair();
        ECPublicKey pub = (ECPublicKey) kp.getPublic();
        byte[] raw = concat(to32(pub.getW().getAffineX()), to32(pub.getW().getAffineY()));

        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[16]; rnd.nextBytes(salt);
        byte[] iv = new byte[12]; rnd.nextBytes(iv);
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] k = f.generateSecret(new PBEKeySpec(pin.toCharArray(), salt, 100_000, 256)).getEncoded();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(k, "AES"), new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(concat(raw, kp.getPrivate().getEncoded()));

        Files.write(new File(out, "staff_public.key").toPath(), raw);
        Files.write(new File(out, "staff_key.krykom").toPath(), concat(concat("KKSK1".getBytes(), salt), concat(iv, ct)));

        byte[] h = MessageDigest.getInstance("SHA-256").digest(raw);
        System.out.println("Staff key generated in " + out.getPath());
        System.out.printf("Staff code (first 8 B of SHA-256): %016x%n", new BigInteger(1, java.util.Arrays.copyOf(h, 8)));
    }

    static byte[] to32(BigInteger v) {
        byte[] b = v.toByteArray();
        if (b.length == 32) return b;
        byte[] r = new byte[32];
        if (b.length > 32) System.arraycopy(b, b.length - 32, r, 0, 32);
        else System.arraycopy(b, 0, r, 32 - b.length, b.length);
        return r;
    }

    static byte[] concat(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }
}
