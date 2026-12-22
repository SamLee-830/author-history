package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

/**
 * Unit tests for {@link AuthorService}.
 *
 * <p>The external API is replaced by a JDK {@link HttpServer} on a random local port that
 * returns canned JSON, so no test touches the network. Any URL that has not been stubbed
 * returns 404, which makes the service throw. A request to the wrong endpoint therefore
 * fails the test straight away.
 */
class AuthorServiceTest {

    private static final String AUTHOR = "epaga";
    private static final ObjectMapper JSON = new ObjectMapper();

    /** What the live API returns when nothing matches the query. */
    private static final String EMPTY_PAGE = page(1, 0);

    private final Map<String, StubResponse> stubs = new ConcurrentHashMap<>();
    private final List<String> requestedUrls = new CopyOnWriteArrayList<>();

    private HttpServer server;
    private AuthorService service;

    @BeforeEach
    void startStubApi() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String url = exchange.getRequestURI().toString();
            requestedUrls.add(url);

            StubResponse stub = stubs.getOrDefault(url, new StubResponse(404, "{}"));
            byte[] body = stub.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(stub.status(), body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();

        service = new AuthorService("http://127.0.0.1:" + server.getAddress().getPort() + "/api");
    }

    @AfterEach
    void stopStubApi() {
        server.stop(0);
    }

    // ---------------------------------------------------------------------
    // 1. Valid author about information
    // ---------------------------------------------------------------------

    @Test
    void returnsAboutTextForExistingAuthor() throws Exception {
        // Arrange
        stub(usersUrl(AUTHOR), page(1, 1, user(AUTHOR, "Java developer")));
        stub(articlesUrl(AUTHOR, 1), EMPTY_PAGE);

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(List.of("Java developer"), history);
    }

    @Test
    void listsAboutTextBeforeArticleTitles() throws Exception {
        // Arrange
        stub(usersUrl(AUTHOR), page(1, 1, user(AUTHOR, "Java developer")));
        stub(articlesUrl(AUTHOR, 1), page(1, 1,
                article("First article", null),
                article("Second article", null)));

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(List.of("Java developer", "First article", "Second article"), history);
    }

    // ---------------------------------------------------------------------
    // 2. Null, empty or missing about information
    // ---------------------------------------------------------------------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void skipsAboutWhenItIsNullEmptyOrBlank(String about) throws Exception {
        // Arrange
        stub(usersUrl(AUTHOR), page(1, 1, user(AUTHOR, about)));
        stub(articlesUrl(AUTHOR, 1), page(1, 1, article("Only article", null)));

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(List.of("Only article"), history);
    }

    @Test
    void skipsAboutWhenFieldIsMissing() throws Exception {
        // Arrange
        String userWithoutAbout = """
                {"username":"epaga"}""";
        stub(usersUrl(AUTHOR), page(1, 1, userWithoutAbout));
        stub(articlesUrl(AUTHOR, 1), page(1, 1, article("Only article", null)));

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(List.of("Only article"), history);
    }

    // ---------------------------------------------------------------------
    // 3. title takes priority over story_title
    // ---------------------------------------------------------------------

    @Test
    void usesTitleWhenBothTitleAndStoryTitleArePresent() throws Exception {
        // Arrange
        stub(usersUrl(AUTHOR), EMPTY_PAGE);
        stub(articlesUrl(AUTHOR, 1), page(1, 1, article("Article title", "Story title")));

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(List.of("Article title"), history);
    }

    // ---------------------------------------------------------------------
    // 4. Fallback to story_title
    // ---------------------------------------------------------------------

    @Test
    void fallsBackToStoryTitleWhenTitleIsNullEmptyOrBlank() throws Exception {
        // Arrange
        stub(usersUrl(AUTHOR), EMPTY_PAGE);
        stub(articlesUrl(AUTHOR, 1), page(1, 1,
                article(null, "Story for null title"),
                article("", "Story for empty title"),
                article("   ", "Story for blank title")));

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(
                List.of("Story for null title", "Story for empty title", "Story for blank title"),
                history);
    }

    // ---------------------------------------------------------------------
    // 5. Skip articles with no usable title
    // ---------------------------------------------------------------------

    @Test
    void skipsArticlesWhenBothTitleAndStoryTitleAreNullOrEmpty() throws Exception {
        // Arrange
        stub(usersUrl(AUTHOR), EMPTY_PAGE);
        stub(articlesUrl(AUTHOR, 1), page(1, 1,
                article(null, null),
                article("", ""),
                article(null, ""),
                article("   ", null),
                "{}",
                article("Kept article", null)));

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(List.of("Kept article"), history);
    }

    // ---------------------------------------------------------------------
    // 6. Pagination
    // ---------------------------------------------------------------------

    @Test
    void collectsTitlesFromEveryPageInOrder() throws Exception {
        // Arrange
        stub(usersUrl(AUTHOR), EMPTY_PAGE);
        stub(articlesUrl(AUTHOR, 1), page(1, 3, article("Page 1 article", null)));
        stub(articlesUrl(AUTHOR, 2), page(2, 3, article("Page 2 article", null)));
        stub(articlesUrl(AUTHOR, 3), page(3, 3, article("Page 3 article", null)));

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(List.of("Page 1 article", "Page 2 article", "Page 3 article"), history);
        assertEquals(
                List.of(usersUrl(AUTHOR),
                        articlesUrl(AUTHOR, 1),
                        articlesUrl(AUTHOR, 2),
                        articlesUrl(AUTHOR, 3)),
                requestedUrls,
                "should request each page exactly once and stop after the last page");
    }

    // ---------------------------------------------------------------------
    // 7. Empty API responses and non-existent authors
    // ---------------------------------------------------------------------

    @Test
    void returnsEmptyHistoryForAuthorThatDoesNotExist() throws Exception {
        // Arrange
        stub(usersUrl("nobody"), EMPTY_PAGE);
        stub(articlesUrl("nobody", 1), EMPTY_PAGE);

        // Act
        List<String> history = service.getAuthorHistory("nobody");

        // Assert
        assertEquals(List.of(), history);
        assertEquals(
                List.of(usersUrl("nobody"), articlesUrl("nobody", 1)),
                requestedUrls,
                "should request the first article page once and not keep paging");
    }

    @Test
    void returnsEmptyHistoryWhenResponsesHaveNoDataOrPageFields() throws Exception {
        // Arrange
        stub(usersUrl(AUTHOR), "{}");
        stub(articlesUrl(AUTHOR, 1), "{}");

        // Act
        List<String> history = service.getAuthorHistory(AUTHOR);

        // Assert
        assertEquals(List.of(), history);
    }

    @Test
    void encodesAuthorNameInRequestUrls() throws Exception {
        // Arrange: URLEncoder turns the space into '+'
        stub(usersUrl("John+Doe"), EMPTY_PAGE);
        stub(articlesUrl("John+Doe", 1), page(1, 1, article("Found by encoded name", null)));

        // Act
        List<String> history = service.getAuthorHistory("John Doe");

        // Assert
        assertEquals(List.of("Found by encoded name"), history);
    }

    // ---------------------------------------------------------------------
    // 8. HTTP request failures
    // ---------------------------------------------------------------------

    @Test
    void throwsIOExceptionWhenAuthorLookupReturnsServerError() {
        // Arrange
        stub(usersUrl(AUTHOR), 500, "{}");

        // Act
        IOException error = assertThrows(IOException.class,
                () -> service.getAuthorHistory(AUTHOR));

        // Assert
        assertTrue(error.getMessage().contains("500"), error.getMessage());
        assertEquals(List.of(usersUrl(AUTHOR)), requestedUrls,
                "should not request articles after the author lookup fails");
    }

    @Test
    void throwsIOExceptionWhenALaterArticlePageFails() {
        // Arrange
        stub(usersUrl(AUTHOR), page(1, 1, user(AUTHOR, "Java developer")));
        stub(articlesUrl(AUTHOR, 1), page(1, 2, article("Page 1 article", null)));
        stub(articlesUrl(AUTHOR, 2), 503, "{}");

        // Act
        IOException error = assertThrows(IOException.class,
                () -> service.getAuthorHistory(AUTHOR));

        // Assert
        assertTrue(error.getMessage().contains("503"), error.getMessage());
    }

    @Test
    void throwsIOExceptionWhenResponseBodyIsNotJson() {
        // Arrange
        stub(usersUrl(AUTHOR), "<html>Service unavailable</html>");

        // Act + Assert
        assertThrows(IOException.class, () -> service.getAuthorHistory(AUTHOR));
    }

    // ---------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------

    private void stub(String url, String body) {
        stub(url, 200, body);
    }

    private void stub(String url, int status, String body) {
        stubs.put(url, new StubResponse(status, body));
    }

    private static String usersUrl(String encodedAuthor) {
        return "/api/article_users?username=" + encodedAuthor;
    }

    private static String articlesUrl(String encodedAuthor, int page) {
        return "/api/articles?author=" + encodedAuthor + "&page=" + page;
    }

    /** One page of results, in the shape the API returns. */
    private static String page(int page, int totalPages, String... items) {
        return """
                {"page":%d,"total_pages":%d,"data":[%s]}"""
                .formatted(page, totalPages, String.join(",", items));
    }

    /** A user record. A null {@code about} is written as JSON null. */
    private static String user(String username, String about) {
        return JSON.createObjectNode()
                .put("username", username)
                .put("about", about)
                .toString();
    }

    /** An article record. Null values are written as JSON null. */
    private static String article(String title, String storyTitle) {
        return JSON.createObjectNode()
                .put("title", title)
                .put("story_title", storyTitle)
                .toString();
    }

    private record StubResponse(int status, String body) {
    }
}
