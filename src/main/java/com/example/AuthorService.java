package com.example;

import java.net.URI;
import java.util.List;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class AuthorService {
    private static final String BASE_URL = "https://jsonmock.hackerrank.com/api";

    private final String baseUrl;

    private final HttpClient httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

    private final ObjectMapper objectMapper = new ObjectMapper();

    public AuthorService() {
        this(BASE_URL);
    }

    /**
     * Package-private so tests can point the service at a local stub server
     * instead of the live API.
     */
    AuthorService(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    private JsonNode fetchJson(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
        

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if(response.statusCode() != 200) {
            throw new IOException(
                "API request failed : " + response.statusCode()
            );
        }

        return objectMapper.readTree(response.body());
    }

    public List<String> getAuthorHistory(String author) throws IOException, InterruptedException {

        List<String> history = new ArrayList<>();

        String encodedAuthor = URLEncoder.encode(author, StandardCharsets.UTF_8);

        String userUrl = baseUrl + "/article_users?username=" + encodedAuthor;

        JsonNode userResponse = fetchJson(userUrl);

        for (JsonNode user : userResponse.path("data")) {
            String about = user.path("about").asText("");

            if (!about.isBlank()) {
                history.add(about);
            }
        }

        addArticles(encodedAuthor, history);

        return history;
    }

    private  String selectTitle(JsonNode article) {
        
        String title = article.path("title").asText("");

        if (!title.isBlank()) {
            return title;
        }

        String storyTitle = article.path("story_title").asText("");
        if(!storyTitle.isBlank()) {
            return storyTitle;
        }

        return null;
    }

    private void addArticles(String author, List<String> history) throws IOException, InterruptedException {

        int page = 1;
        int totalPages;

        do {
            String articleUrl = baseUrl + "/articles?author=" + author + "&page=" + page;

            JsonNode articleResponse = fetchJson(articleUrl);

            totalPages = articleResponse.path("total_pages").asInt(0);

            for(JsonNode article : articleResponse.path("data")) {

            String title = selectTitle(article);

            if(title != null) {
                history.add(title);
            }
            }

            page++;

        } while(page <= totalPages);

    }
}
