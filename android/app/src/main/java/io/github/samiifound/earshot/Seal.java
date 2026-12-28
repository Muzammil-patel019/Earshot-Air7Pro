package io.github.samiifound.earshot;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts what is synced, with a key made from the code both devices know. It uses HMAC-SHA256 as a
 * stream cipher and signs the result with a second key, like Seal in wifi_sync.py on the PC.
 */
final class Seal {
    static final String LETTERS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    static final int CODE_LENGTH = 16;
    static final int TAG = 32;
    static final int START = 16;
    private static final int ROUNDS = 100000;
    private static final int BIGGEST = 8 << 20;

    private final byte[] secret;
    private final byte[] sign;
    private final SecureRandom random = new SecureRandom();

    Seal(byte[] key) {
        secret = Arrays.copyOfRange(key, 0, 32);
        sign = Arrays.copyOfRange(key, 32, 64);
    }

    /** The key for a code someone typed, or null if it has a typing mistake. */
    static byte[] keyOf(String typed) {
        String code = typed.toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "")
                .replace('O', '0').replace('I', '1').replace('L', '1');
        if (code.length() != CODE_LENGTH) return null;
        int total = 3;
        for (int i = 0; i < CODE_LENGTH; i++) {
            int letter = LETTERS.indexOf(code.charAt(i));
            if (letter < 0) return null;
            if (i < CODE_LENGTH - 1) total = (total * 7 + letter + 1) % 31;
            else if (letter != total) return null;
        }
        try {
            byte[] salt = "Earshot sync".getBytes("US-ASCII");
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(
                    new PBEKeySpec(code.toCharArray(), salt, ROUNDS, 512)).getEncoded();
        } catch (GeneralSecurityException | java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (byte[] part : parts) all.write(part, 0, part.length);
        return all.toByteArray();
    }

    byte[] randomBytes(int count) {
        byte[] bytes = new byte[count];
        random.nextBytes(bytes);
        return bytes;
    }

    private static Mac mac(byte[] key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    byte[] tag(byte[]... parts) {
        return mac(sign).doFinal(join(parts));
    }

    private byte[] cipher(byte[] start, byte[] data) {
        Mac mac = mac(secret);
        byte[] mixed = new byte[data.length];
        byte[] block = null;
        for (int i = 0; i < data.length; i++) {
            if (i % 32 == 0) {
                mac.update(start);
                block = mac.doFinal(ByteBuffer.allocate(4).putInt(i / 32).array());
            }
            mixed[i] = (byte) (data[i] ^ block[i % 32]);
        }
        return mixed;
    }

    byte[] close(byte[] context, byte[] text) {
        Deflater deflater = new Deflater();
        deflater.setInput(text);
        deflater.finish();
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        while (!deflater.finished()) packed.write(buffer, 0, deflater.deflate(buffer));
        deflater.end();
        byte[] start = randomBytes(START);
        byte[] hidden = cipher(start, packed.toByteArray());
        return join(start, hidden, tag(context, start, hidden));
    }

    /** The text, or null if it wasn't sealed with this key for this occasion. */
    byte[] open(byte[] context, byte[] sealed) {
        if (sealed.length < START + TAG) return null;
        byte[] start = Arrays.copyOfRange(sealed, 0, START);
        byte[] hidden = Arrays.copyOfRange(sealed, START, sealed.length - TAG);
        byte[] signed = Arrays.copyOfRange(sealed, sealed.length - TAG, sealed.length);
        if (!MessageDigest.isEqual(signed, tag(context, start, hidden))) return null;
        Inflater inflater = new Inflater();
        inflater.setInput(cipher(start, hidden));
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        try {
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if ((count == 0 && !inflater.finished()) || text.size() > BIGGEST) return null;
                text.write(buffer, 0, count);
            }
            return text.toByteArray();
        } catch (DataFormatException e) {
            return null;
        } finally {
            inflater.end();
        }
    }
}
