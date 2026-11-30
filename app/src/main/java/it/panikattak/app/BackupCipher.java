package it.panikattak.app;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/** Versioned authenticated envelope. Each version fixes its KDF cost before any derivation. */
final class BackupCipher {
    private static final byte[] MAGIC = {'P','A','N','I','K','B','A','K'};
    private static final byte VERSION = 1;
    private static final int SALT = 16, NONCE = 12, TAG = 16;
    private static final int HEADER = MAGIC.length + 1 + SALT + NONCE;
    static final int OVERHEAD = HEADER + TAG;
    static final int MAX_PHRASE = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    static boolean encrypted(byte[] bytes) {
        if (bytes.length < MAGIC.length) return false;
        for (int i=0;i<MAGIC.length;i++)if(bytes[i]!=MAGIC[i])return false;
        return true;
    }

    static byte[] encrypt(byte[] plain, char[] phrase) throws GeneralSecurityException {
        byte[] header = new byte[HEADER];
        RANDOM.nextBytes(header);
        System.arraycopy(MAGIC, 0, header, 0, MAGIC.length);
        header[MAGIC.length] = VERSION;
        byte[] body = cipher(Cipher.ENCRYPT_MODE, header, phrase).doFinal(plain);
        byte[] archive = Arrays.copyOf(header, header.length + body.length);
        System.arraycopy(body, 0, archive, header.length, body.length);
        return archive;
    }

    static byte[] decrypt(byte[] archive, char[] phrase) throws IOException, GeneralSecurityException {
        if (!encrypted(archive) || archive.length < OVERHEAD || archive[MAGIC.length] != VERSION)
            throw new IOException("Unsupported encrypted backup");
        return cipher(Cipher.DECRYPT_MODE, Arrays.copyOf(archive, HEADER), phrase)
                .doFinal(archive, HEADER, archive.length - HEADER);
    }

    private static Cipher cipher(int mode, byte[] header, char[] phrase) throws GeneralSecurityException {
        if (phrase.length == 0 || phrase.length > MAX_PHRASE) throw new GeneralSecurityException("Invalid phrase length");
        int saltAt = MAGIC.length + 1;
        Argon2Parameters params = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(32 * 1024).withIterations(3).withParallelism(1)
                .withSalt(Arrays.copyOfRange(header, saltAt, saltAt + SALT)).build();
        byte[] key = new byte[32];
        try {
            var kdf = new Argon2BytesGenerator();
            kdf.init(params);
            kdf.generateBytes(phrase, key);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(TAG * 8, header, saltAt + SALT, NONCE));
            cipher.updateAAD(header);
            return cipher;
        } finally {
            params.clear();
            Arrays.fill(key, (byte) 0);
        }
    }
}
