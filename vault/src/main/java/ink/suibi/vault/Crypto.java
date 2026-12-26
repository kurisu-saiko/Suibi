package ink.suibi.vault;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

final class Crypto {
  private static final SecureRandom RNG = new SecureRandom();
  static final int OVERHEAD = 12 + 16;
  static final int MEMORY_KIB = 19456, PASSES = 2, LANES = 1;

  static byte[] random(int length) {
    byte[] b = new byte[length];
    RNG.nextBytes(b);
    return b;
  }

  static byte[] derive(char[] phrase, byte[] salt) {
    Argon2Parameters p =
        new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(PASSES)
            .withMemoryAsKB(MEMORY_KIB)
            .withParallelism(LANES)
            .withSalt(salt)
            .build();
    byte[] key = new byte[32];
    try {
      Argon2BytesGenerator kdf = new Argon2BytesGenerator();
      kdf.init(p);
      kdf.generateBytes(phrase, key);
      return key;
    } finally {
      Arrays.fill(phrase, '\0');
      p.clear();
    }
  }

  static byte[] seal(byte[] key, byte[] authenticated, byte[] plain)
      throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    byte[] iv = random(12);
    cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
    cipher.updateAAD(authenticated);
    byte[] ciphertext = cipher.doFinal(plain);
    return ByteBuffer.allocate(iv.length + ciphertext.length).put(iv).put(ciphertext).array();
  }

  static byte[] open(byte[] key, byte[] authenticated, byte[] sealed)
      throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(
        Cipher.DECRYPT_MODE,
        new SecretKeySpec(key, "AES"),
        new GCMParameterSpec(128, sealed, 0, 12));
    cipher.updateAAD(authenticated);
    return cipher.doFinal(sealed, 12, sealed.length - 12);
  }
}
