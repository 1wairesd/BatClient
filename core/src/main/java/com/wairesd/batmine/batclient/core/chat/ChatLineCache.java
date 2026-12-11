package com.wairesd.batmine.batclient.core.chat;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Решение «перестраивать ли разобранную ленту строк вкладки» — §13.
 *
 * <p>Рендеру нужны строки, уже нарезанные по ширине. Эта работа не зависит от кадра:
 * результат меняется только когда меняется содержимое вкладки ({@link ChatTab#revision}),
 * ширина текстовой области, ширина префикса времени или сам шрифт. До C7 перенос вызывался
 * на каждое сообщение буфера каждый кадр (буфер — {@link ChatTab#MAX_MESSAGES} сообщений),
 * то есть десятки тысяч вызовов в секунду на окно; здесь остаётся ровно один ответ
 * «актуально».</p>
 *
 * <p>Тип {@code T} — версионный: в 1.21 это список строк на {@code OrderedText}, в 26.x —
 * на {@code FormattedCharSequence}. Ядро содержимое не рассматривает, только хранит и
 * сравнивает ключи, поэтому класс не тянет зависимости от Minecraft.</p>
 *
 * <p>{@code fontStamp} нужен потому, что шрифт живёт вне вкладки: после перезагрузки
 * ресурсов ({@code F3+A}/{@code F3+T}) объект шрифта новый, а содержимое ленты — нет, и без
 * этого признака кеш продолжал бы отдавать перенос, посчитанный прежним шрифтом.</p>
 *
 * <p>Ключи — слабые: удалённая вкладка (её больше никто не держит) уносит и свою запись,
 * так что кеш не может пережить сам чат-объект. Потокобезопасности нет и не нужно:
 * кешем пользуется только поток рендера.</p>
 */
public final class ChatLineCache<T> {

    /** Условия, при которых разобранная лента остаётся верной. Строится ядром, не адаптером. */
    private record Key(long revision, int textWidth, int timestampWidth, int fontStamp) {}

    private record Cached<T>(Key key, T lines) {}

    private final Map<ChatTab, Cached<T>> entries = new WeakHashMap<>();

    /**
     * Актуальная лента для вкладки либо {@code null}, если пора перестраивать.
     *
     * @param timestampWidth ширина префикса времени, 0 если префикса нет
     * @param fontStamp      идентификатор шрифта, на котором считался перенос
     */
    public T lines(ChatTab tab, int textWidth, int timestampWidth, int fontStamp) {
        Cached<T> cached = entries.get(tab);
        if (cached == null) return null;
        if (!cached.key().equals(key(tab, textWidth, timestampWidth, fontStamp))) {
            entries.remove(tab);
            return null;
        }
        return cached.lines();
    }

    /** Запоминает результат перестроения, пока не изменится один из признаков ленты. */
    public void remember(ChatTab tab, int textWidth, int timestampWidth, int fontStamp, T lines) {
        entries.put(tab, new Cached<>(key(tab, textWidth, timestampWidth, fontStamp), lines));
    }

    /** Забыть всё: выход из мира, смена клиента — контекст строк больше не действителен. */
    public void clear() {
        entries.clear();
    }

    /** Число вкладок с кешированной лентой — для диагностики и тестов. */
    public int size() {
        return entries.size();
    }

    private static Key key(ChatTab tab, int textWidth, int timestampWidth, int fontStamp) {
        return new Key(tab.revision, textWidth, timestampWidth, fontStamp);
    }
}
