package chatchaos;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Reads YouTube live chat on its own thread so the game never freezes. */
public class YouTubeChat {
    private static final String API = "https://www.googleapis.com/youtube/v3/";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String key, videoId;
    private final int pollSeconds;
    private ScheduledExecutorService executor;
    private String liveChatId, pageToken;

    /** viewer channel id -> vote (1..3) */
    public final Map<String, Integer> votes = new ConcurrentHashMap<>();
    public volatile boolean votingOpen;
    public volatile String status = "جاري الاتصال...";

    public YouTubeChat(String key, String video, int pollSeconds) {
        this.key = key.trim();
        this.videoId = videoId(video);
        this.pollSeconds = Math.max(5, pollSeconds);
    }

    static String videoId(String text) {
        String t = text.trim();
        var m = java.util.regex.Pattern.compile("(?:v=|/live/|youtu\\.be/)([A-Za-z0-9_-]{11})").matcher(t);
        return m.find() ? m.group(1) : t;
    }

    public void start() {
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "chatchaos-youtube");
            thread.setDaemon(true);
            return thread;
        });
        executor.schedule(this::poll, 0, TimeUnit.SECONDS);
    }

    public void stop() {
        if (executor != null) executor.shutdownNow();
    }

    private void poll() {
        int wait = pollSeconds;
        try {
            if (liveChatId == null) {
                JsonObject video = get("videos?part=liveStreamingDetails&id=" + enc(videoId));
                var items = video.getAsJsonArray("items");
                if (items.isEmpty()) throw new IllegalStateException("الفيديو مش موجود");
                JsonElement id = items.get(0).getAsJsonObject()
                        .getAsJsonObject("liveStreamingDetails").get("activeLiveChatId");
                if (id == null) throw new IllegalStateException("البث مش شغال دلوقتي");
                liveChatId = id.getAsString();
            }
            String url = "liveChat/messages?part=snippet,authorDetails&maxResults=2000&liveChatId=" + enc(liveChatId);
            if (pageToken != null) url += "&pageToken=" + enc(pageToken);
            JsonObject page = get(url);
            // The first page is old history, so it does not count.
            if (pageToken != null && votingOpen) {
                for (JsonElement element : page.getAsJsonArray("items")) {
                    JsonObject item = element.getAsJsonObject();
                    JsonElement text = item.getAsJsonObject("snippet").get("displayMessage");
                    if (text == null) continue;
                    int vote = parseVote(text.getAsString());
                    if (vote > 0) {
                        votes.put(item.getAsJsonObject("authorDetails").get("channelId").getAsString(), vote);
                    }
                }
            }
            pageToken = page.get("nextPageToken").getAsString();
            wait = Math.max(wait, page.get("pollingIntervalMillis").getAsInt() / 1000);
            status = "متصل";
        } catch (Exception e) {
            status = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            wait = 30;
        }
        if (!executor.isShutdown()) executor.schedule(this::poll, wait, TimeUnit.SECONDS);
    }

    /** Accepts 1, 222222, ٣ ... */
    static int parseVote(String message) {
        String t = message.trim().replace('١', '1').replace('٢', '2').replace('٣', '3');
        return t.matches("1+|2+|3+") ? t.charAt(0) - '0' : 0;
    }

    private JsonObject get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(API + path))
                .header("X-Goog-Api-Key", key).timeout(Duration.ofSeconds(15)).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("YouTube error " + response.statusCode() + " (راجع المفتاح أو الحد اليومي)");
        }
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
