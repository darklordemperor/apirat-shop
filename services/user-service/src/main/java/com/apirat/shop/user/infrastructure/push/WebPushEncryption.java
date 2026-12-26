package com.apirat.shop.user.infrastructure.push;

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** RFC 8291: encrypts a message so that only the browser can read it, and not the push service that passes it on. */
final class WebPushEncryption {

    static final int SALT_LENGTH = 16;
    private static final int COORDINATE_LENGTH = 32;
    private static final int POINT_LENGTH = 1 + 2 * COORDINATE_LENGTH;
    private static final int AUTH_SECRET_LENGTH = 16;
    private static final int RECORD_SIZE = 4096;
    private static final byte UNCOMPRESSED = 4;
    /** Ends the last record, and there is only one. */
    private static final byte LAST_RECORD = 2;

    private WebPushEncryption() {}

    static KeyPair newKeyPair() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    /** {@code sender} must be new for every message, and so must {@code salt}. */
    static byte[] encrypt(byte[] message, String browserKey, String authSecret, KeyPair sender, byte[] salt)
            throws GeneralSecurityException {
        ECPublicKey receiverKey = decodePublicKey(browserKey);
        byte[] senderPoint = encodePoint((ECPublicKey) sender.getPublic());
        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(sender.getPrivate());
        agreement.doPhase(receiverKey, true);

        byte[] keyInfo = concat("WebPush: info\0".getBytes(US_ASCII), encodePoint(receiverKey), senderPoint);
        byte[] inputKey = hkdf(decodeAuthSecret(authSecret), agreement.generateSecret(), keyInfo, 32);
        byte[] contentKey = hkdf(salt, inputKey, "Content-Encoding: aes128gcm\0".getBytes(US_ASCII), 16);
        byte[] nonce = hkdf(salt, inputKey, "Content-Encoding: nonce\0".getBytes(US_ASCII), 12);

        // Not weak: the key, and with it the nonce, is used for this message only (RFC 8188)
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(contentKey, "AES"), new GCMParameterSpec(128, nonce));
        byte[] encrypted = cipher.doFinal(concat(message, new byte[] {LAST_RECORD}));
        return ByteBuffer.allocate(salt.length + 4 + 1 + senderPoint.length + encrypted.length)
                .put(salt)
                .putInt(RECORD_SIZE)
                .put((byte) senderPoint.length)
                .put(senderPoint)
                .put(encrypted)
                .array();
    }

    static byte[] encodePoint(ECPublicKey key) {
        return ByteBuffer.allocate(POINT_LENGTH)
                .put(UNCOMPRESSED)
                .put(fixedLength(key.getW().getAffineX()))
                .put(fixedLength(key.getW().getAffineY()))
                .array();
    }

    static ECPublicKey decodePublicKey(String encoded) throws GeneralSecurityException {
        byte[] point = Base64.getUrlDecoder().decode(encoded);
        if (point.length != POINT_LENGTH || point[0] != UNCOMPRESSED) {
            throw new GeneralSecurityException("Not a public key of a browser");
        }
        BigInteger x = new BigInteger(1, point, 1, COORDINATE_LENGTH);
        BigInteger y = new BigInteger(1, point, 1 + COORDINATE_LENGTH, COORDINATE_LENGTH);
        ECPublicKey anyKey = (ECPublicKey) newKeyPair().getPublic();
        return (ECPublicKey)
                KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), anyKey.getParams()));
    }

    static byte[] decodeAuthSecret(String encoded) throws GeneralSecurityException {
        byte[] secret = Base64.getUrlDecoder().decode(encoded);
        if (secret.length != AUTH_SECRET_LENGTH) {
            throw new GeneralSecurityException("Not a secret of a browser");
        }
        return secret;
    }

    /** RFC 5869, for at most 32 bytes. */
    private static byte[] hkdf(byte[] salt, byte[] inputKey, byte[] info, int length) throws GeneralSecurityException {
        byte[] pseudoRandomKey = hmac(salt, inputKey);
        return Arrays.copyOf(hmac(pseudoRandomKey, concat(info, new byte[] {1})), length);
    }

    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    private static byte[] fixedLength(BigInteger coordinate) {
        byte[] bytes = coordinate.toByteArray();
        byte[] fixed = new byte[COORDINATE_LENGTH];
        int length = Math.min(bytes.length, COORDINATE_LENGTH);
        System.arraycopy(bytes, bytes.length - length, fixed, COORDINATE_LENGTH - length, length);
        return fixed;
    }

    private static byte[] concat(byte[]... parts) {
        ByteBuffer all = ByteBuffer.allocate(
                Arrays.stream(parts).mapToInt(part -> part.length).sum());
        Arrays.stream(parts).forEach(all::put);
        return all.array();
    }
}
