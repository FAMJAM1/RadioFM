package dev.famjam.radiofm.radio;

public class AudioDecoderFactory {
    public static AudioDecoder create(String url) throws Exception {
        // RU: ссылку задаёт игрок, ходит по ней сервер | US: the player sets the link, the server fetches it
        SafeUrls.ensureAllowed(url);

        if (SoundCloudResolver.isSoundCloud(url)) {
            SoundCloudResolver.Resolved resolved = SoundCloudResolver.resolve(url);
            String source;
            if (resolved.url() != null) {
                SafeUrls.ensureAllowed(resolved.url()); // RU: адрес новый, тоже чужой | US: a new address, also untrusted
                source = resolved.url();
            } else {
                source = SoundCloudHlsSource.prepare(resolved.hlsPlaylists(), resolved.title(), resolved.author(), resolved.durationMs());
            }
            LavaPlayerAudioDecoder decoder = new LavaPlayerAudioDecoder(source);
            decoder.setFallbackInfo(resolved.title(), resolved.author());
            return decoder;
        }
        return new LavaPlayerAudioDecoder(url);
    }
}
