package com.composerai.api.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class CompanyLogoProviderTest {

    private static final InetAddress PUBLIC_CDN_ADDRESS = literalAddress(new byte[] {(byte) 142, (byte) 250, 72, 14});

    private HttpClient httpClient;
    private CompanyLogoProvider provider;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        httpClient = mock(HttpClient.class);
        provider = new CompanyLogoProvider(httpClient, host -> {
            if ("localhost".equalsIgnoreCase(host) || host.endsWith(".internal")) {
                return new InetAddress[] {literalAddress(new byte[] {127, 0, 0, 1})};
            }
            if ("private-target.example".equalsIgnoreCase(host)) {
                return new InetAddress[] {literalAddress(new byte[] {10, 0, 0, 5})};
            }
            if (isIpLiteral(host)) {
                try {
                    return InetAddress.getAllByName(host);
                } catch (UnknownHostException e) {
                    throw new IllegalArgumentException(e);
                }
            }
            return new InetAddress[] {PUBLIC_CDN_ADDRESS};
        });
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "   ",
                "example.com?sz=999",
                "example.com&other=1",
                "example.com=1",
                "example.com#frag",
                "user@example.com",
                "example.com:8080",
                "../etc",
                "example.com/foo",
                "https://example.com",
                "http://example.com/path",
                "example.com%2ffoo",
                ".example.com",
                "example.com.",
                "example..com",
                "localhost",
                "127.0.0.1",
                "169.254.169.254",
                "192.168.1.1",
                "[::1]",
                "exam ple.com",
                "bad_domain.com",
                "-bad.example.com",
                "bad-.example.com",
                "\uFFFF.com",
                "bad\u0000.com",
                "bad\u3000.com"
            })
    void logoUrlForDomain_rejectsInjectionAndMalformedDomainsWithoutOutboundRequests(String candidateDomain) {
        Optional<String> resolved = provider.logoUrlForDomain(candidateDomain);

        assertTrue(resolved.isEmpty(), () -> "Expected rejection for domain: " + candidateDomain);
        verifyNoInteractions(httpClient);
    }

    @Test
    void logoUrlForDomain_rejectsOverlongLabelAndOverlongTotalLength() {
        String overlongLabel = "a".repeat(64) + ".com";
        String overlongDomain =
                "a".repeat(63) + "." + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(62); // 254 chars

        assertTrue(provider.logoUrlForDomain(overlongLabel).isEmpty());
        assertTrue(provider.logoUrlForDomain(overlongDomain).isEmpty());
        verifyNoInteractions(httpClient);
    }

    @Test
    void logoUrlForDomain_acceptsMaxLength253Domain() throws Exception {
        String maxDomain =
                "a".repeat(63) + "." + "b".repeat(63) + "." + "c".repeat(63) + "." + "d".repeat(61); // 253 chars
        assertEquals(253, maxDomain.length());

        URI expectedUri = URI.create("https://www.google.com/s2/favicons?domain=" + maxDomain + "&sz=128");
        HttpResponse<byte[]> okResponse = mockImageResponse(200, expectedUri, "image/png", pngBytes(32, 32));
        when(httpClient.<byte[]>send(any(HttpRequest.class), any())).thenReturn(okResponse);

        Optional<String> resolved = provider.logoUrlForDomain(maxDomain);

        assertEquals(Optional.of(expectedUri.toString()), resolved);
    }

    @Test
    void logoUrlForDomain_normalizesAsciiAndIdnDomainsAndFollowsSafeGoogleRedirect() throws Exception {
        URI googleUri = URI.create("https://www.google.com/s2/favicons?domain=xn--bcher-kva.de&sz=128");
        URI gstaticRedirectUri = URI.create(
                "https://t1.gstatic.com/faviconV2?client=SOCIAL&type=FAVICON&url=http://xn--bcher-kva.de&size=128");

        HttpResponse<byte[]> redirectResponse = mockRedirectResponse(301, googleUri, gstaticRedirectUri.toString());
        HttpResponse<byte[]> imageResponse = mockImageResponse(200, gstaticRedirectUri, "image/png", pngBytes(64, 64));

        when(httpClient.<byte[]>send(any(HttpRequest.class), any()))
                .thenReturn(redirectResponse)
                .thenReturn(imageResponse);

        Optional<String> resolved = provider.logoUrlForDomain("  BÜCHER.DE  ");

        assertEquals(Optional.of(googleUri.toString()), resolved);
        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(2)).send(requestCaptor.capture(), any());
        assertEquals(googleUri, requestCaptor.getAllValues().get(0).uri());
        assertEquals(gstaticRedirectUri, requestCaptor.getAllValues().get(1).uri());
    }

    @Test
    void logoUrlForDomain_fallsBackToFaviconKitAndParentDomainOnProviderMiss() throws Exception {
        URI subGoogle = URI.create("https://www.google.com/s2/favicons?domain=mail.github.com&sz=128");
        URI subFaviconKit = URI.create("https://api.faviconkit.com/mail.github.com/128");
        URI parentGoogle = URI.create("https://www.google.com/s2/favicons?domain=github.com&sz=128");

        HttpResponse<byte[]> notFoundSubGoogle = mockStatusResponse(404, subGoogle);
        HttpResponse<byte[]> tinyFaviconKit = mockImageResponse(200, subFaviconKit, "image/png", pngBytes(1, 1));
        HttpResponse<byte[]> okParentGoogle = mockImageResponse(200, parentGoogle, "image/png", pngBytes(32, 32));

        when(httpClient.<byte[]>send(any(HttpRequest.class), any()))
                .thenReturn(notFoundSubGoogle)
                .thenReturn(tinyFaviconKit)
                .thenReturn(okParentGoogle);

        Optional<String> resolved = provider.logoUrlForDomain("Mail.GitHub.com");

        assertEquals(Optional.of(parentGoogle.toString()), resolved);
    }

    @ParameterizedTest
    @MethodSource("unsafeRedirectTargets")
    void logoUrlForDomain_blocksUnsafeRedirectsBeforeConnecting(String unsafeLocation) throws Exception {
        URI googleUri = URI.create("https://www.google.com/s2/favicons?domain=github.com&sz=128");
        URI faviconKitUri = URI.create("https://api.faviconkit.com/github.com/128");

        HttpResponse<byte[]> googleRedirect = mockRedirectResponse(301, googleUri, unsafeLocation);
        HttpResponse<byte[]> faviconKit404 = mockStatusResponse(404, faviconKitUri);

        when(httpClient.<byte[]>send(any(HttpRequest.class), any()))
                .thenReturn(googleRedirect)
                .thenReturn(faviconKit404);

        Optional<String> resolved = provider.logoUrlForDomain("github.com");

        assertTrue(resolved.isEmpty());
        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(2)).send(requestCaptor.capture(), any());
        assertEquals(
                List.of(googleUri, faviconKitUri),
                requestCaptor.getAllValues().stream().map(HttpRequest::uri).toList());
    }

    @Test
    void logoUrlForDomain_rejectsExcessiveRedirectHopsAndUnsafeFinalUri() throws Exception {
        URI googleUri = URI.create("https://www.google.com/s2/favicons?domain=github.com&sz=128");
        URI hop1 = URI.create("https://t1.gstatic.com/hop1");
        URI hop2 = URI.create("https://t1.gstatic.com/hop2");
        URI hop3 = URI.create("https://t1.gstatic.com/hop3");
        URI hop4 = URI.create("https://t1.gstatic.com/hop4");
        URI faviconKitUri = URI.create("https://api.faviconkit.com/github.com/128");

        HttpResponse<byte[]> r0 = mockRedirectResponse(301, googleUri, hop1.toString());
        HttpResponse<byte[]> r1 = mockRedirectResponse(301, hop1, hop2.toString());
        HttpResponse<byte[]> r2 = mockRedirectResponse(301, hop2, hop3.toString());
        HttpResponse<byte[]> r3 = mockRedirectResponse(301, hop3, hop4.toString());
        HttpResponse<byte[]> unsafeFinalResponse =
                mockImageResponse(200, URI.create("https://127.0.0.1/evil.png"), "image/png", pngBytes(32, 32));

        when(httpClient.<byte[]>send(any(HttpRequest.class), any()))
                .thenReturn(r0)
                .thenReturn(r1)
                .thenReturn(r2)
                .thenReturn(r3)
                .thenReturn(unsafeFinalResponse);

        Optional<String> resolved = provider.logoUrlForDomain("github.com");

        assertTrue(resolved.isEmpty());
        verify(httpClient, times(5)).send(any(HttpRequest.class), any());
    }

    private static Stream<Arguments> unsafeRedirectTargets() {
        return Stream.of(
                Arguments.of("http://t1.gstatic.com/favicon.png"),
                Arguments.of("https://127.0.0.1/secret.png"),
                Arguments.of("https://169.254.169.254/latest/meta-data/"),
                Arguments.of("https://10.0.0.1/internal.png"),
                Arguments.of("https://100.64.0.5/tailnet.png"),
                Arguments.of("https://[::1]/secret.png"),
                Arguments.of("https://[fc00::1]/ula.png"),
                Arguments.of("https://localhost/secret.png"),
                Arguments.of("https://metadata.google.internal/computeMetadata/v1/"),
                Arguments.of("https://private-target.example/logo.png"),
                Arguments.of("https://user:pass@t1.gstatic.com/logo.png"));
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<byte[]> mockRedirectResponse(int statusCode, URI requestUri, String location) {
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(statusCode);
        when(response.uri()).thenReturn(requestUri);
        when(response.headers())
                .thenReturn(HttpHeaders.of(Map.of("location", List.of(location)), (headerName, headerValue) -> true));
        return response;
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<byte[]> mockStatusResponse(int statusCode, URI requestUri) {
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(statusCode);
        when(response.uri()).thenReturn(requestUri);
        when(response.headers()).thenReturn(HttpHeaders.of(Map.of(), (headerName, headerValue) -> true));
        return response;
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<byte[]> mockImageResponse(
            int statusCode, URI requestUri, String contentType, byte[] body) {
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(statusCode);
        when(response.uri()).thenReturn(requestUri);
        when(response.body()).thenReturn(body);
        when(response.headers())
                .thenReturn(HttpHeaders.of(
                        Map.of("content-type", List.of(contentType)), (headerName, headerValue) -> true));
        return response;
    }

    private static byte[] pngBytes(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private static InetAddress literalAddress(byte[] bytes) {
        try {
            return InetAddress.getByAddress(bytes);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isIpLiteral(String host) {
        return host.indexOf(':') >= 0 || host.chars().allMatch(ch -> (ch >= '0' && ch <= '9') || ch == '.');
    }
}
