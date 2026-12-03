package com.composerai.api.service;

import com.composerai.api.util.StringUtils;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.IDN;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class CompanyLogoProvider {

    private static final Logger logger = LoggerFactory.getLogger(CompanyLogoProvider.class);
    private static final String GOOGLE_S2_TEMPLATE = "https://www.google.com/s2/favicons?domain=%s&sz=%d";
    private static final String FAVICON_KIT_TEMPLATE = "https://api.faviconkit.com/%s/%d";
    private static final int DEFAULT_SIZE = 128;
    private static final int MIN_ACCEPTED_SIZE = 32; // realistic lower bound for remote favicon providers
    private static final int MAX_DOMAIN_LENGTH = 253;
    private static final int MAX_RAW_DOMAIN_INPUT_LENGTH = 1024;
    private static final int MAX_REDIRECT_HOPS = 3;
    private static final int HTTP_OK = 200;
    private static final Set<Integer> REDIRECT_STATUS_CODES = Set.of(301, 302, 303, 307, 308);
    private static final int IPV4_BYTE_LENGTH = 4;
    private static final int IPV6_BYTE_LENGTH = 16;
    private static final int IPV4_BYTE_MASK = 0xFF;
    private static final int IPV4_CGNAT_FIRST_OCTET = 100;
    private static final int IPV4_CGNAT_SECOND_OCTET_MIN = 64;
    private static final int IPV4_CGNAT_SECOND_OCTET_MAX = 127;
    private static final int IPV6_ULA_MASK = 0xFE;
    private static final int IPV6_ULA_PREFIX = 0xFC;
    private static final Pattern ASCII_DOMAIN_PATTERN =
            Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$");
    private static final Pattern NUMERIC_TLD_PATTERN = Pattern.compile("\\.[0-9]+$");
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(4);
    private static final Duration TTL = Duration.ofHours(6);
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(REQUEST_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private static final String GENERIC_PERSON_AVATAR =
            "data:image/svg+xml;base64,PHN2ZyB4bWxucz0naHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmcnIHZpZXdCb3g9JzAgMCAxMjggMTI4Jz48ZGVmcz48bGluZWFyR3JhZGllbnQgaWQ9J2cnIHgxPScwJScgeTE9JzAlJyB4Mj0nMCUnIHkyPScxMDAlJz48c3RvcCBvZmZzZXQ9JzAlJyBzdG9wLWNvbG9yPScjMWUyOTNiJy8+PHN0b3Agb2Zmc2V0PScxMDAlJyBzdG9wLWNvbG9yPScjMGYxNzJhJy8+PC9saW5lYXJHcmFkaWVudD48L2RlZnM+PHJlY3Qgd2lkdGg9JzEyOCcgaGVpZ2h0PScxMjgnIHJ4PSczMicgZmlsbD0ndXJsKCNnKScvPjxjaXJjbGUgY3g9JzY0JyBjeT0nNDgnIHI9JzI0JyBmaWxsPSdyZ2JhKDI1NSwyNTUsMjU1LDAuODUpJy8+PHBhdGggZD0nTTMyIDEwOGMwLTE3LjY3MyAxNC4zMjctMzIgMzItMzJzMzIgMTQuMzI3IDMyIDMyJyBmaWxsPSdyZ2JhKDI1NSwyNTUsMjU1LDAuNzUpJy8+PC9zdmc+";

    private final ConcurrentMap<String, CachedLogo> inMemoryCache = new ConcurrentHashMap<>();
    private final HttpClient httpClient;
    private final Function<String, InetAddress[]> hostResolver;

    @Autowired
    public CompanyLogoProvider() {
        this(HTTP_CLIENT, CompanyLogoProvider::resolveHostAddresses);
    }

    CompanyLogoProvider(HttpClient httpClient, Function<String, InetAddress[]> hostResolver) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.hostResolver = Objects.requireNonNull(hostResolver, "hostResolver must not be null");
    }

    // TODO replace with shared cache provider when available.
    public Optional<String> logoUrlForDomain(String domain) {
        Optional<String> normalizedCandidate = normalizeDomain(domain);
        if (normalizedCandidate.isEmpty()) {
            return Optional.empty();
        }
        String normalized = normalizedCandidate.get();

        CachedLogo cached = inMemoryCache.get(normalized);
        if (cached != null && !cached.isExpired()) {
            return cached.url();
        }

        Optional<String> resolved =
                fetchValidatedLogo(normalized).or(() -> parentDomain(normalized).flatMap(this::fetchValidatedLogo));
        inMemoryCache.put(normalized, new CachedLogo(resolved.orElse(null), Instant.now()));
        resolved.ifPresentOrElse(
                url -> logger.debug(
                        "Accepted company logo from Google S2 for domain={} size={}px", normalized, DEFAULT_SIZE),
                () -> logger.debug("Rejected company logo for domain={} due to validation failure", normalized));
        return resolved;
    }

    private Optional<String> parentDomain(String domain) {
        if (domain == null || domain.isBlank()) {
            return Optional.empty();
        }
        int firstDot = domain.indexOf('.');
        if (firstDot <= 0 || firstDot == domain.length() - 1) {
            return Optional.empty();
        }
        String candidate = domain.substring(firstDot + 1);
        if (candidate.contains(".")) {
            return Optional.of(candidate);
        }
        return Optional.empty();
    }

    public String fallbackAvatarUrl() {
        return GENERIC_PERSON_AVATAR;
    }

    private Optional<String> normalizeDomain(String domain) {
        if (StringUtils.isBlank(domain)) {
            return Optional.empty();
        }

        String trimmed = domain.trim().toLowerCase(Locale.ROOT);
        if (trimmed.length() > MAX_RAW_DOMAIN_INPUT_LENGTH) {
            return Optional.empty();
        }

        final String asciiDomain;
        try {
            asciiDomain = IDN.toASCII(trimmed, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            logger.debug("Failed to normalize domain: {}", domain, e);
            return Optional.empty();
        }

        if (asciiDomain.length() > MAX_DOMAIN_LENGTH
                || !ASCII_DOMAIN_PATTERN.matcher(asciiDomain).matches()
                || NUMERIC_TLD_PATTERN.matcher(asciiDomain).find()) {
            return Optional.empty();
        }

        return Optional.of(asciiDomain);
    }

    private Optional<String> fetchValidatedLogo(String normalizedDomain) {
        return fetchFromProvider(normalizedDomain, GOOGLE_S2_TEMPLATE, "Google S2")
                .or(() -> fetchFromProvider(normalizedDomain, FAVICON_KIT_TEMPLATE, "FaviconKit"));
    }

    private Optional<String> fetchFromProvider(String normalizedDomain, String template, String providerName) {
        String encodedDomain = URLEncoder.encode(normalizedDomain, StandardCharsets.UTF_8);
        String url = String.format(Locale.ROOT, template, encodedDomain, DEFAULT_SIZE);
        try {
            Optional<HttpResponse<byte[]>> responseCandidate = sendFollowingSafeRedirects(URI.create(url));
            if (responseCandidate.isEmpty()) {
                return Optional.empty();
            }
            HttpResponse<byte[]> response = responseCandidate.get();
            if (response.statusCode() != HTTP_OK) {
                logger.debug(
                        "{} logo request failed for domain={} status={}",
                        providerName,
                        normalizedDomain,
                        response.statusCode());
                return Optional.empty();
            }

            byte[] body = response.body();
            if (body == null || body.length == 0) {
                logger.debug("{} logo response empty for domain={}", providerName, normalizedDomain);
                return Optional.empty();
            }

            String contentType = response.headers().firstValue("content-type").orElse("");
            if (!contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
                logger.debug(
                        "{} logo content-type invalid for domain={} type={}",
                        providerName,
                        normalizedDomain,
                        contentType);
                return Optional.empty();
            }

            if (!hasAcceptableDimensions(body)) {
                logger.debug(
                        "{} logo dimensions below threshold for domain={} (required>={})",
                        providerName,
                        normalizedDomain,
                        MIN_ACCEPTED_SIZE);
                return Optional.empty();
            }

            return Optional.of(url);
        } catch (IOException e) {
            logger.debug("{} logo request IO failure for domain={}", providerName, normalizedDomain, e);
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.debug("{} logo request interrupted for domain={}", providerName, normalizedDomain, e);
            return Optional.empty();
        } catch (IllegalArgumentException e) {
            logger.debug("{} logo request invalid URI for domain={} url={}", providerName, normalizedDomain, url, e);
            return Optional.empty();
        }
    }

    private Optional<HttpResponse<byte[]>> sendFollowingSafeRedirects(URI initialUri)
            throws IOException, InterruptedException {
        URI currentUri = initialUri;
        for (int hopCount = 0; hopCount <= MAX_REDIRECT_HOPS; hopCount++) {
            if (!isAllowedRemoteUri(currentUri)) {
                logger.debug("Blocked unsafe logo URI={}", currentUri);
                return Optional.empty();
            }
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(currentUri)
                    .timeout(REQUEST_TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (!REDIRECT_STATUS_CODES.contains(response.statusCode())) {
                URI finalUri = response.uri();
                if (finalUri == null || (!finalUri.equals(currentUri) && !isAllowedRemoteUri(finalUri))) {
                    logger.debug("Blocked unsafe final logo URI={}", finalUri);
                    return Optional.empty();
                }
                return Optional.of(response);
            }
            if (hopCount == MAX_REDIRECT_HOPS) {
                logger.debug("Exceeded maximum redirect hops ({}) for logo URI={}", MAX_REDIRECT_HOPS, initialUri);
                return Optional.empty();
            }
            Optional<String> locationHeader = response.headers().firstValue("location");
            if (locationHeader.isEmpty() || locationHeader.get().isBlank()) {
                return Optional.empty();
            }
            currentUri = currentUri.resolve(locationHeader.get().trim());
        }
        return Optional.empty();
    }

    private boolean isAllowedRemoteUri(URI candidateUri) {
        if (candidateUri == null || !"https".equalsIgnoreCase(candidateUri.getScheme())) {
            return false;
        }
        if (candidateUri.getRawUserInfo() != null) {
            return false;
        }
        String host = candidateUri.getHost();
        if (StringUtils.isBlank(host)) {
            return false;
        }
        String normalizedHost = host.endsWith(".")
                ? host.substring(0, host.length() - 1).toLowerCase(Locale.ROOT)
                : host.toLowerCase(Locale.ROOT);
        if (normalizedHost.isEmpty()
                || "localhost".equals(normalizedHost)
                || normalizedHost.endsWith(".localhost")
                || normalizedHost.endsWith(".local")
                || normalizedHost.endsWith(".internal")) {
            return false;
        }

        final InetAddress[] resolvedAddresses;
        try {
            resolvedAddresses = hostResolver.apply(normalizedHost);
        } catch (RuntimeException e) {
            logger.debug("Failed to resolve logo host={}", normalizedHost, e);
            return false;
        }
        if (resolvedAddresses == null || resolvedAddresses.length == 0) {
            return false;
        }
        for (InetAddress address : resolvedAddresses) {
            if (address == null || isPrivateOrReservedAddress(address)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isPrivateOrReservedAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] rawAddress = address.getAddress();
        if (rawAddress.length == IPV4_BYTE_LENGTH) {
            int firstOctet = rawAddress[0] & IPV4_BYTE_MASK;
            int secondOctet = rawAddress[1] & IPV4_BYTE_MASK;
            if (firstOctet == 0) {
                return true;
            }
            return firstOctet == IPV4_CGNAT_FIRST_OCTET
                    && secondOctet >= IPV4_CGNAT_SECOND_OCTET_MIN
                    && secondOctet <= IPV4_CGNAT_SECOND_OCTET_MAX;
        }
        if (rawAddress.length == IPV6_BYTE_LENGTH) {
            int firstByte = rawAddress[0] & IPV4_BYTE_MASK;
            return (firstByte & IPV6_ULA_MASK) == IPV6_ULA_PREFIX;
        }
        return true;
    }

    private static InetAddress[] resolveHostAddresses(String host) {
        try {
            return InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Unresolvable host: " + host, e);
        }
    }

    private boolean hasAcceptableDimensions(byte[] imageBytes) {
        try (ByteArrayInputStream in = new ByteArrayInputStream(imageBytes)) {
            BufferedImage image = ImageIO.read(in);
            if (image == null) {
                return false;
            }
            return image.getWidth() >= MIN_ACCEPTED_SIZE && image.getHeight() >= MIN_ACCEPTED_SIZE;
        } catch (IOException e) {
            logger.debug("Failed to inspect company logo dimensions", e);
            return false;
        }
    }

    private record CachedLogo(String urlValue, Instant cachedAt) {
        boolean isExpired() {
            return cachedAt.plus(TTL).isBefore(Instant.now());
        }

        Optional<String> url() {
            return Optional.ofNullable(urlValue);
        }
    }
}
