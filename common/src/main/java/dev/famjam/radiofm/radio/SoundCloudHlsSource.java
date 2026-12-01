package dev.famjam.radiofm.radio;

import com.sedmelluq.discord.lavaplayer.container.adts.AdtsAudioTrack;
import com.sedmelluq.discord.lavaplayer.player.AudioPlayerManager;
import com.sedmelluq.discord.lavaplayer.source.AudioSourceManager;
import com.sedmelluq.discord.lavaplayer.track.AudioItem;
import com.sedmelluq.discord.lavaplayer.track.AudioReference;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sedmelluq.discord.lavaplayer.track.AudioTrackInfo;

import java.io.ByteArrayInputStream;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RU: играет треки SoundCloud, у которых есть только HLS. Ключ одноразовый и выдаётся только здесь:
 *     игрок не может подсунуть его как ссылку, чтобы сервер сходил по чужому адресу
 * US: plays SoundCloud tracks that only have HLS. The key is single-use and issued only here: a player
 *     cannot type one in as a link to make the server fetch a foreign address
 */
public final class SoundCloudHlsSource implements AudioSourceManager {

    private static final String PREFIX = "radiofm-soundcloud-hls:";
    private static final Pattern INIT_SEGMENT = Pattern.compile("#EXT-X-MAP:URI=\"([^\"]+)\"");
    /** RU: кусок длится около 10с, это с большим запасом | US: a piece lasts about 10s, this leaves plenty of room */
    private static final int MAX_DOWNLOAD_BYTES = 32 * 1024 * 1024;
    private static final int DOWNLOAD_ATTEMPTS = 2;

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final Map<String, Prepared> PREPARED = new ConcurrentHashMap<>();

    private record Prepared(AudioTrackInfo info, List<String> segments, FragmentedAac.Config config) {
    }

    /**
     * RU: первый вариант, который удалось разобрать: у части треков первым идёт формат, который ADTS не вмещает
     * US: the first variant that parses: on some tracks the first one is a format ADTS cannot hold
     *
     * @return RU: идентификатор для LavaPlayer | US: the identifier for LavaPlayer
     */
    static String prepare(List<String> playlists, String title, String author, long durationMs) throws IOException {
        IOException last = new IOException("SoundCloud: no HLS variants");
        for (String playlist : playlists) {
            try {
                String text = new String(download(playlist), java.nio.charset.StandardCharsets.UTF_8);
                Matcher init = INIT_SEGMENT.matcher(text);
                if (!init.find()) {
                    throw new IOException("SoundCloud: HLS playlist without an fMP4 header");
                }
                URI base = URI.create(playlist);
                FragmentedAac.Config config = FragmentedAac.parseInit(download(base.resolve(init.group(1)).toString()));
                List<String> segments = new ArrayList<>();
                for (String line : text.split("\\R")) {
                    if (!line.isBlank() && !line.startsWith("#")) {
                        segments.add(base.resolve(line.trim()).toString());
                    }
                }
                String key = PREFIX + UUID.randomUUID();
                AudioTrackInfo info = new AudioTrackInfo(title == null ? "" : title, author == null ? "" : author,
                        durationMs, key, false, null);
                PREPARED.put(key, new Prepared(info, List.copyOf(segments), config));
                return key;
            } catch (IOException e) {
                last = e;
            }
        }
        throw last;
    }

    @Override
    public AudioItem loadItem(AudioPlayerManager manager, AudioReference reference) {
        Prepared prepared = reference.identifier == null ? null : PREPARED.remove(reference.identifier);
        if (prepared == null) {
            return null;
        }
        return new AdtsAudioTrack(prepared.info(), new SegmentStream(prepared.segments(), prepared.config()));
    }

    /**
     * RU: качает следующий кусок, только когда кончился текущий: длинный трек не лежит в памяти целиком
     * US: fetches the next piece only when the current one runs out: a long track is never held in memory whole
     */
    private static final class SegmentStream extends InputStream {

        private final List<String> segments;
        private final FragmentedAac.Config config;
        private int next;
        private InputStream current = InputStream.nullInputStream();

        private SegmentStream(List<String> segments, FragmentedAac.Config config) {
            this.segments = segments;
            this.config = config;
        }

        @Override
        public int read() throws IOException {
            byte[] single = new byte[1];
            return read(single, 0, 1) < 0 ? -1 : single[0] & 0xFF;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            while (true) {
                int count = current.read(buffer, offset, length);
                if (count > 0 || length == 0) {
                    return count;
                }
                if (next >= segments.size()) {
                    return -1;
                }
                current = new ByteArrayInputStream(FragmentedAac.toAdts(download(segments.get(next++)), config));
            }
        }
    }

    private static byte[] download(String url) throws IOException {
        SafeUrls.ensureAllowed(url); // RU: адрес из ответа сервера, тоже чужой | US: an address from a server's reply, also untrusted
        IOException failure = null;
        for (int attempt = 0; attempt < DOWNLOAD_ATTEMPTS; attempt++) {
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(30))
                        .header("User-Agent", "Mozilla/5.0")
                        .GET().build();
                HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream body = response.body()) {
                    if (response.statusCode() != 200) {
                        throw new IOException("SoundCloud HLS: HTTP " + response.statusCode());
                    }
                    byte[] bytes = body.readNBytes(MAX_DOWNLOAD_BYTES + 1);
                    if (bytes.length > MAX_DOWNLOAD_BYTES) {
                        throw new IOException("SoundCloud HLS: piece is too large");
                    }
                    return bytes;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("SoundCloud HLS: interrupted", e);
            } catch (IOException e) {
                failure = e;
            }
        }
        throw failure;
    }

    @Override
    public String getSourceName() {
        return "radiofm-soundcloud-hls";
    }

    @Override
    public boolean isTrackEncodable(AudioTrack track) {
        return false;
    }

    @Override
    public void encodeTrack(AudioTrack track, DataOutput output) {
    }

    @Override
    public AudioTrack decodeTrack(AudioTrackInfo info, DataInput input) {
        return null;
    }

    @Override
    public void shutdown() {
    }
}
