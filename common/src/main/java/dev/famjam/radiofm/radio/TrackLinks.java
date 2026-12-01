package dev.famjam.radiofm.radio;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RU: кнопка «поделиться» даёт текст вокруг ссылки («Listen to X by Y on #SoundCloud https://...»),
 *     а поле ввода выкидывает перевод строки, так что ссылка может прилипнуть к тексту
 * US: a share button puts text around the link ("Listen to X by Y on #SoundCloud https://..."),
 *     and the input field drops the line break, so the link may end up glued to the text
 */
public final class TrackLinks {

    private static final Pattern LINK = Pattern.compile("https?://[^\\s\"'<>]+", Pattern.CASE_INSENSITIVE);

    private TrackLinks() {
    }

    /** RU: без ссылки строка остаётся как есть, ошибку увидит игрок | US: with no link the text stays as is, the player sees the error */
    public static String extract(String text) {
        Matcher matcher = LINK.matcher(text);
        return matcher.find() ? matcher.group() : text.trim();
    }
}
