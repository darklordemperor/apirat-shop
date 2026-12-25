package com.apirat.shop.user.infrastructure.push;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.apirat.shop.user.application.port.PushSender;
import com.apirat.shop.user.domain.model.PushSubscription;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Sends messages to browsers over the push services of their makers (RFC 8030), and signs them (RFC 8292). */
@Component
public class WebPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(WebPushSender.class);
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();
    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    /** How long a push service keeps a message for a phone that is off. */
    private static final Duration KEEP = Duration.ofDays(1);

    private static final Duration SIGNATURE_VALID = Duration.ofHours(12);

    private final PushKeyStore keyStore;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final String contact;
    /** Never follows a redirect, which could lead anywhere. */
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    private final SecureRandom random = new SecureRandom();
    private volatile Keys keys;

    public WebPushSender(
            PushKeyStore keyStore, JsonMapper jsonMapper, Clock clock, @Value("${app.site-url}") String siteUrl) {
        this.keyStore = keyStore;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        // Push services want an address with HTTPS here, also from a computer of a developer
        this.contact = siteUrl.replaceFirst("^http:", "https:");
    }

    @Override
    public String publicKey() {
        return keys().encodedPublicKey();
    }

    @Override
    public boolean canEncryptFor(String browserKey, String authSecret) {
        try {
            WebPushEncryption.encrypt(new byte[0], browserKey, authSecret, WebPushEncryption.newKeyPair(), newSalt());
            return true;
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            return false;
        }
    }

    @Override
    public Result send(PushSubscription subscription, PushMessage message) {
        URI endpoint = URI.create(subscription.endpoint());
        try {
            byte[] body = WebPushEncryption.encrypt(
                    jsonMapper.writeValueAsBytes(message),
                    subscription.browserKey(),
                    subscription.authSecret(),
                    WebPushEncryption.newKeyPair(),
                    newSalt());
            HttpResponse<Void> response = http.send(
                    HttpRequest.newBuilder(endpoint)
                            .timeout(TIMEOUT)
                            .header("TTL", String.valueOf(KEEP.toSeconds()))
                            .header("Content-Encoding", "aes128gcm")
                            .header("Content-Type", "application/octet-stream")
                            .header("Authorization", "vapid t=" + sign(endpoint) + ", k=" + publicKey())
                            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                            .build(),
                    HttpResponse.BodyHandlers.discarding());
            return resultOf(response.statusCode(), endpoint);
        } catch (IOException ex) {
            log.warn(
                    "Push service {} cannot be reached: {}",
                    endpoint.getHost(),
                    ex.getClass().getSimpleName());
            return Result.TRY_LATER;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Result.TRY_LATER;
        } catch (GeneralSecurityException ex) {
            log.warn("A push message could not be encrypted", ex);
            return Result.REFUSED;
        }
    }

    private static Result resultOf(int status, URI endpoint) {
        if (status >= 200 && status < 300) {
            return Result.SENT;
        }
        if (status == 404 || status == 410) {
            return Result.SUBSCRIPTION_ENDED;
        }
        // Without the path, which is the secret of the browser
        log.warn("Push service {} answered {}", endpoint.getHost(), status);
        return status == 429 || status >= 500 ? Result.TRY_LATER : Result.REFUSED;
    }

    private String sign(URI endpoint) throws GeneralSecurityException {
        String header = BASE64.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(UTF_8));
        String claims = BASE64.encodeToString(jsonMapper.writeValueAsBytes(Map.of(
                "aud",
                endpoint.getScheme() + "://" + endpoint.getAuthority(),
                "exp",
                Instant.now(clock).plus(SIGNATURE_VALID).getEpochSecond(),
                "sub",
                contact)));
        Signature signature = Signature.getInstance("SHA256withECDSAinP1363Format");
        signature.initSign(keys().privateKey());
        signature.update((header + "." + claims).getBytes(UTF_8));
        return header + "." + claims + "." + BASE64.encodeToString(signature.sign());
    }

    private byte[] newSalt() {
        byte[] salt = new byte[WebPushEncryption.SALT_LENGTH];
        random.nextBytes(salt);
        return salt;
    }

    private Keys keys() {
        Keys loaded = keys;
        if (loaded == null) {
            try {
                PushKeyStore.StoredKeys stored = keyStore.keepFirst(WebPushEncryption.newKeyPair());
                KeyFactory factory = KeyFactory.getInstance("EC");
                loaded = new Keys(
                        factory.generatePrivate(new PKCS8EncodedKeySpec(stored.privateKey())),
                        BASE64.encodeToString(WebPushEncryption.encodePoint(
                                (ECPublicKey) factory.generatePublic(new X509EncodedKeySpec(stored.publicKey())))));
                keys = loaded;
            } catch (GeneralSecurityException ex) {
                throw new IllegalStateException("The key for push messages cannot be used", ex);
            }
        }
        return loaded;
    }

    private record Keys(PrivateKey privateKey, String encodedPublicKey) {}
}
