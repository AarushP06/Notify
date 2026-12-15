package com.notify.collection;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * NTF-48: reads a source's notice feed over HTTPS. The feed is a JSON array of notices:
 * <pre>
 * [{"fullName": "…", "birthYear": 1948, "deathDate": "2026-12-12", "city": "…",
 *   "publishedOn": "2026-12-13", "noticeText": "…", "url": "https://…"}]
 * </pre>
 */
@Component
class HttpNoticeFeed implements NoticeFeed {

    private static final ParameterizedTypeReference<List<CollectedNotice>> NOTICES = new ParameterizedTypeReference<>() {
    };

    private final RestClient client;

    HttpNoticeFeed() {
        var http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        var requestFactory = new JdkClientHttpRequestFactory(http);
        requestFactory.setReadTimeout(Duration.ofSeconds(30));
        this.client = RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public List<CollectedNotice> fetch(ObituarySource source) {
        try {
            List<CollectedNotice> notices = client.get()
                    .uri(URI.create(source.getFeedUrl()))
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(NOTICES);
            return notices == null ? List.of() : notices;
        } catch (RestClientResponseException exception) {
            throw new NoticeFeedException("The source answered with HTTP " + exception.getStatusCode().value() + ".",
                    exception);
        } catch (ResourceAccessException exception) {
            throw new NoticeFeedException("The source could not be reached in time.", exception);
        } catch (RestClientException | IllegalArgumentException exception) {
            throw new NoticeFeedException("The source's notices could not be read.", exception);
        }
    }
}
