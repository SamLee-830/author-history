# Author History

A Java 21 console application that builds an author's history from the HackerRank mock REST APIs. It is a take-home assessment solution for `getAuthorHistory(String author)`.

## Project overview

`AuthorService.getAuthorHistory(String author)` reads two endpoints under `https://jsonmock.hackerrank.com/api`:

1. `article_users`, for the author's `about` text.
2. `articles`, for every article the author has written, page by page.

It returns one list: the `about` text first (when it has a value), then the article titles in the order the API returns them. `App` is a small console front end that asks for an author name and prints the list.

## Assessment requirements

`getAuthorHistory(String author)` must:

1. Request `GET /api/article_users?username={author}` and add the user's `about` text if it is not null or empty.
2. Request `GET /api/articles?author={author}&page={n}` for every page, from 1 to `total_pages`.
3. For each article, add `title`. If `title` is null or empty, add `story_title` instead. If both are null or empty, skip the article.
4. Return the `about` text followed by the titles.

## Key features

- Reads the `about` text and every page of articles for an author.
- Uses `title`, falls back to `story_title`, and skips articles with neither.
- Treats JSON `null`, missing fields, empty strings and whitespace-only strings as "no value".
- URL-encodes the author name, so names with spaces or symbols are sent safely.
- Throws `IOException` on a non-200 response, invalid JSON, a network error or a request with no response within 15 seconds.
- Includes an offline test suite that runs against a local HTTP server, with no mocking library.

## Technology stack

| Component | Version | Used for |
|---|---|---|
| Java | 21 | Language (`maven.compiler.release` is 21) |
| `java.net.http.HttpClient` | JDK 21 | HTTP requests |
| Jackson Databind | 2.18.3 | JSON parsing |
| JUnit Jupiter | 5.11.4 | Unit tests, including parameterised tests |
| `com.sun.net.httpserver.HttpServer` | JDK 21 | Local stub API in the tests |
| Maven | 3.6.3 or later | Build (Compiler plugin 3.13.0, Surefire 3.5.2) |
| Exec Maven Plugin | Resolved by Maven on first use | Running `App` from Maven. Not declared in `pom.xml`. |

## Prerequisites

- JDK 21 or later (`java -version`).
- Maven 3.6.3 or later (`mvn -v`). This is the minimum for the plugin versions in `pom.xml`.
- Internet access on the first build, so Maven can download dependencies.
- Internet access to `jsonmock.hackerrank.com` to run the application. The tests do not need it.

## Project structure

```text
author-history/
├── pom.xml
├── README.md
└── src/
    ├── main/java/com/example/
    │   ├── App.java                  Console entry point: reads a name, prints the history
    │   └── AuthorService.java        API calls, pagination and title rules
    └── test/java/com/example/
        ├── AppTest.java              Placeholder test (asserts true)
        └── AuthorServiceTest.java    Unit tests for AuthorService against a local HTTP server
```

## Build and run

Run every command from the `author-history` directory, where `pom.xml` is.

Build:

```bash
mvn clean compile
```

Run the application and enter an author name when prompted:

```bash
mvn -q compile exec:java "-Dexec.mainClass=com.example.App"
```

Example session:

```text
Enter author name : WisNorCan

Author: WisNorCan
Total history items: 2
-------------------------
bayesian optimist
Switch from Chrome to Firefox
```

The first item is the `about` text and the second is the author's only article. The data comes from the live API, so results can change.

To pass the name in without typing it:

```bash
echo WisNorCan | mvn -q compile exec:java "-Dexec.mainClass=com.example.App"
```

An author with no record prints `Total history items: 0` and `No history found.` If a request fails, the application prints `API request failed : ...` to standard error.

Notes:

- `-q` hides Maven's build log, so only the application output shows.
- Keep the quotes around `-Dexec.mainClass=...`. PowerShell splits the argument without them. They are harmless in bash.
- `mvn package` builds `target/author-history-1.0-SNAPSHOT.jar`, but that jar has no `Main-Class` entry and does not include Jackson. Use the `exec:java` command above to run the application.

## Run the tests

Run the full suite:

```bash
mvn clean test
```

Run one test class or one test method:

```bash
mvn test "-Dtest=AuthorServiceTest"
mvn test "-Dtest=AuthorServiceTest#collectsTitlesFromEveryPageInOrder"
```

The quotes matter in PowerShell, where `#` starts a comment. Surefire writes reports to `target/surefire-reports/`.

The suite runs 18 tests: 17 in `AuthorServiceTest` (13 test methods, one of them parameterised with 4 inputs) and 1 placeholder in `AppTest`. When this README was written, `mvn clean test` reported `Tests run: 18, Failures: 0, Errors: 0, Skipped: 0`.

## Implementation approach

### Request flow

1. URL-encode the author name once, using `URLEncoder` with UTF-8. A space becomes `+`.
2. Request `article_users?username=...`. For each record in `data`, add `about` if it has a value.
3. Request `articles?author=...&page=n` for each page, and add the selected title of each article.
4. Return the list.

Every request goes through one private method, `fetchJson`. It sends a `GET` with a 15-second timeout, follows redirects, checks for status 200 and parses the body with Jackson.

### Pagination

`addArticles` uses a `do`/`while` loop:

- It always requests page 1.
- It reads `total_pages` from each response and stops once the next page number is greater than that value.
- If `total_pages` is missing or 0, it stops after page 1.

That is `1 + max(1, total_pages)` requests in total, sent one after another.

### Title fallback

`selectTitle` returns `title` if it has a value, otherwise `story_title` if that has a value, otherwise `null`. A `null` result means the article is skipped.

| `title` | `story_title` | Result |
|---|---|---|
| `"A"` | `"B"` | `A` |
| null, missing, empty or blank | `"B"` | `B` |
| null, missing, empty or blank | null, missing, empty or blank | Skipped |

### Null handling

Fields are read with `JsonNode.path(...)`, which returns a "missing" node instead of `null`, then `asText("")`, which turns JSON `null` and missing fields into `""`. The code then checks `isBlank()`. As a result:

- JSON `null`, a missing field, `""` and whitespace-only text are all treated as no value.
- A missing `data` array is treated as empty, and a missing `total_pages` as 0.
- An unexpected response shape gives an empty result, not a `NullPointerException`.

### Exception handling

`getAuthorHistory` declares `IOException` and `InterruptedException` and does not swallow either.

| Failure | Result |
|---|---|
| Status other than 200 | `IOException` with the message `API request failed : <status>` |
| Body is not valid JSON | Jackson parsing exception, which is a subclass of `IOException` |
| Network error, or no response within 15 seconds | `IOException` from `HttpClient` (`HttpTimeoutException` for a timeout) |
| Thread interrupted | `InterruptedException` |

Any failure stops the whole call, so the caller never gets a partial history. There are no retries. `App` catches both exceptions and prints a message to standard error. For `InterruptedException` it also restores the thread's interrupt flag.

## Testing strategy

### Dependency injection

`AuthorService` has two constructors:

```java
public AuthorService()            // uses https://jsonmock.hackerrank.com/api
AuthorService(String baseUrl)     // package-private, used by the tests
```

The tests are in the same package (`com.example`), so they can use the second constructor to point the service at a local server. `App` uses the public one. The tests inject the base URL rather than the `HttpClient`, so the real client, the status check and the JSON parsing all run in every test.

### Local HTTP server

`AuthorServiceTest` starts a JDK `HttpServer` on `127.0.0.1` with a random free port before each test, and stops it after. Each test registers canned JSON for exact URLs, such as `/api/articles?author=epaga&page=2`. The server:

- returns the registered status and body for a matching URL
- returns 404 for any other URL, so a request to the wrong endpoint fails the test straight away
- records every requested URL, so tests can check which pages were requested and in what order

No test calls the live API. Each test follows the Arrange-Act-Assert pattern.

### Coverage

| Area | Tests |
|---|---|
| Valid `about` | `returnsAboutTextForExistingAuthor`, `listsAboutTextBeforeArticleTitles` |
| Null, empty, blank or missing `about` | `skipsAboutWhenItIsNullEmptyOrBlank` (4 inputs), `skipsAboutWhenFieldIsMissing` |
| `title` takes priority | `usesTitleWhenBothTitleAndStoryTitleArePresent` |
| Fallback to `story_title` | `fallsBackToStoryTitleWhenTitleIsNullEmptyOrBlank` |
| Skipping untitled articles | `skipsArticlesWhenBothTitleAndStoryTitleAreNullOrEmpty` |
| Pagination | `collectsTitlesFromEveryPageInOrder` |
| Empty responses, unknown author, name encoding | `returnsEmptyHistoryForAuthorThatDoesNotExist`, `returnsEmptyHistoryWhenResponsesHaveNoDataOrPageFields`, `encodesAuthorNameInRequestUrls` |
| HTTP failures | `throwsIOExceptionWhenAuthorLookupReturnsServerError`, `throwsIOExceptionWhenALaterArticlePageFails`, `throwsIOExceptionWhenResponseBodyIsNotJson` |

Not covered by tests:

- Refused connections, timeouts and interrupts. These come straight from `HttpClient`.
- The `App` console class. `AppTest` is only a placeholder.

## Time and space complexity

Let P be the number of article pages (`total_pages`), A the total number of articles, and U the number of user records returned (normally 0 or 1).

| Measure | Complexity | Notes |
|---|---|---|
| HTTP requests | O(P) | Exactly `1 + max(1, P)` requests, sent one after another. Network latency dominates the run time. |
| Processing time | O(U + A) | Each record is visited once. JSON parsing is linear in the size of each response. |
| Space | O(U + A) | The result list. Only one page's JSON tree is held at a time. |

## AI assistance disclosure

This project was developed with help from Claude (Opus 5.5), Anthropic's AI assistant, used through Claude Code in VS Code. The author wrote the core `AuthorService` and `App` implementation. Claude was used to:

- Review `AuthorService` against the live API. The review found that articles were requested from `/article_users?author=` instead of `/articles?author=`, and the endpoint was corrected.
- Add the package-private `AuthorService(String baseUrl)` constructor so the service can be tested against a local server.
- Write `AuthorServiceTest`, and change `AppTest` from JUnit 4 to JUnit 5 imports so the test build compiles.
- Draft this README. The commands and example output were checked by running them.
