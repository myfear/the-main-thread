package com.themainthread.workshop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GeneratedSiteIT {
    private static final Path EXPORT = Path.of("target", "roq");
    private static final URI EXERCISE_DEV_UI = URI.create("http://localhost:8080/q/dev-ui/dev-services");
    private static final List<String> ROUTES = List.of("", "lab-overview/", "exercises/environment/",
            "exercises/configure-mcp/", "exercises/rest-service/", "exercises/persistence/", "exercises/containers/",
            "exercises/qute-ui/", "exercises/wrap-up/", "troubleshooting/", "downloads/", "further-readings/", "notices/");
    private static final Pattern FENCE = Pattern.compile("^```[^\\n]*\\n(.*?)^```[ \\t]*$", Pattern.MULTILINE | Pattern.DOTALL);
    private static final Map<String, Document> pages = new LinkedHashMap<>();
    private static URI site;

    @BeforeAll
    static void readExport() throws IOException {
        String origin = System.getProperty("site.url", System.getenv().getOrDefault("SITE_URL", "http://localhost:8000"));
        String rootPath = System.getProperty("quarkus.http.root-path",
                System.getenv().getOrDefault("QUARKUS_HTTP_ROOT_PATH", "/"));
        String prefix = rootPath.replaceAll("^/+|/+$", "");
        site = URI.create(origin).resolve(prefix.isEmpty() ? "/" : "/" + prefix + "/");
        for (String route : ROUTES) {
            Path file = EXPORT.resolve(route).resolve("index.html");
            assertTrue(Files.isRegularFile(file), "Missing exported page: " + file);
            pages.put(route, Jsoup.parse(Files.readString(file), site.resolve(route).toString()));
        }
        pages.put("404.html", Jsoup.parse(Files.readString(EXPORT.resolve("404.html")), site.resolve("404.html").toString()));
    }

    @Test
    void localLinksAssetsAndHeadingTargetsExistUnderTheDeploymentPath() {
        for (Document page : pages.values()) {
            for (Element element : page.select("a[href], link[href], img[src], script[src]")) {
                URI url = URI.create(element.absUrl(element.hasAttr("href") ? "href" : "src"));
                if (!site.resolve("/").equals(url.resolve("/")) || EXERCISE_DEV_UI.equals(url)) {
                    continue;
                }
                String reference = page.location() + " links to " + url;
                String route = localRoute(url);
                Path target = EXPORT.resolve(route);
                if (Files.isDirectory(target)) {
                    target = target.resolve("index.html");
                }
                assertTrue(Files.isRegularFile(target), reference);
                if (url.getFragment() != null && !url.getFragment().isEmpty() && pages.containsKey(route)) {
                    assertNotNull(pages.get(route).getElementById(url.getFragment()), reference);
                }
            }
        }
    }

    @Test
    void examplesCanBeCopiedExactlyAsWritten() throws IOException {
        for (String route : ROUTES) {
            String name = route.isEmpty() ? "index" : route.substring(0, route.length() - 1);
            String markdown = Files.readString(Path.of("content", name + ".md")).replace("\r\n", "\n");
            List<String> expected = FENCE.matcher(markdown).results().map(match -> match.group(1)).toList();
            List<String> rendered = pages.get(route).select("pre > code").stream().map(Element::wholeText).toList();
            assertEquals(expected, rendered, route + " copyable examples");
        }
    }

    @Test
    void linksPrintedInTheWorkshopPdfReachTheirHeadings() {
        Document troubleshooting = pages.get("troubleshooting/");
        for (String id : List.of("maven-not-found-sdkman", "mcp-tools-never-appear",
                "quarkus-agent-mcp-server-fails-to-start", "maven-wrapper-rejected-by-mcp",
                "tests-fail-or-runner-stuck", "podman-errors", "container-cannot-reach-postgresql")) {
            assertNotNull(troubleshooting.getElementById(id), "Missing PDF destination: troubleshooting/#" + id);
        }
    }

    @Test
    void notFoundPageOffersTwoRoutesBackIntoTheWorkshop() {
        Document notFound = pages.get("404.html");
        assertEquals("Page not found", notFound.select("main h1").text());
        Set<String> links = new HashSet<>();
        for (Element link : notFound.select("main p a[href]")) {
            links.add(link.absUrl("href"));
        }
        assertTrue(links.contains(site.toString()), "Missing recovery link to the workshop home");
        assertTrue(links.contains(site.resolve("troubleshooting/").toString()), "Missing recovery link to troubleshooting");
    }

    @Test
    void participantsCanTakeEitherRouteAndRevealTheAnswers() {
        Document containers = pages.get("exercises/containers/");
        for (String route : List.of("exercises/wrap-up/", "exercises/qute-ui/")) {
            String destination = site.resolve(route).toString();
            assertTrue(containers.select("main a[href]").stream()
                    .anyMatch(link -> destination.equals(link.absUrl("href"))), "Missing exercise link to " + route);
        }
        Document wrapUp = pages.get("exercises/wrap-up/");
        assertEquals(2, wrapUp.select("details > summary:matchesOwn(^Answer$)").size());
        assertEquals(7, pages.values().stream().mapToInt(page -> page.select("aside.callout-success").size()).sum());
    }

    @Test
    void downloadableFilesKeepTheirBytesAndSuggestedNames() throws IOException {
        Map<String, String> downloads = Map.of("AGENTS.md.txt", "AGENTS.md", "mcp-quarkus-agent.json", "mcp.json",
                "LAB-1113-Lab-Guide.pdf", "LAB-1113-Lab-Guide.pdf", "LAB-1113-Lab-Intro.pptx", "LAB-1113-Lab-Intro.pptx");
        for (var download : downloads.entrySet()) {
            String relative = "downloads/" + download.getKey();
            Element link = pages.get("downloads/").select("a[download]").stream()
                    .filter(item -> item.absUrl("href").equals(site.resolve(relative).toString()))
                    .findFirst().orElseThrow(() -> new AssertionError("Missing download: " + relative));
            String filename = link.attr("download").isEmpty() ? download.getKey() : link.attr("download");
            assertEquals(download.getValue(), filename);
            assertEquals(-1L, Files.mismatch(Path.of("public").resolve(relative), EXPORT.resolve(relative)), relative);
        }
    }

    @Test
    void searchAndSitemapPointToPublishedPages() throws IOException {
        JsonNode index = new ObjectMapper().readTree(EXPORT.resolve("search-index.json").toFile());
        Set<String> searchRoutes = new HashSet<>();
        boolean foundMavenHeading = false;
        for (JsonNode result : index) {
            URI url = URI.create(result.required("url").asText());
            String route = localRoute(url);
            searchRoutes.add(route);
            if ("troubleshooting/".equals(route) && "maven-not-found-sdkman".equals(url.getFragment())) {
                foundMavenHeading = true;
                assertTrue(result.required("title").asText().contains("Maven not found"));
                assertFalse(result.required("content").asText().isBlank());
            }
        }
        assertTrue(foundMavenHeading, "Search must include the Maven troubleshooting section");
        assertEquals(Set.copyOf(ROUTES), searchRoutes, "Search should index only workshop pages");

        Document sitemap = Jsoup.parse(Files.readString(EXPORT.resolve("sitemap.xml")), "", Parser.xmlParser());
        Set<String> sitemapRoutes = new HashSet<>();
        for (Element loc : sitemap.select("url > loc")) {
            sitemapRoutes.add(localRoute(URI.create(loc.text())));
        }
        assertEquals(Set.copyOf(ROUTES), sitemapRoutes, "The sitemap should contain only workshop pages");
    }

    private static String localRoute(URI url) {
        assertEquals(site.resolve("/"), url.resolve("/"), "Unexpected origin in " + url);
        String path = url.normalize().getPath();
        String prefix = site.getPath();
        assertTrue(path.startsWith(prefix), url + " leaves deployment path " + prefix);
        return path.substring(prefix.length());
    }
}
