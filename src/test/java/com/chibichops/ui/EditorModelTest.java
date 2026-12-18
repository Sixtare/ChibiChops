package com.chibichops.ui;

import com.chibichops.domain.TestVideos;
import com.chibichops.domain.VideoInfo;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorModelTest {

    private final VideoInfo a = TestVideos.h264WithAac(Path.of("a.mp4"));
    private final VideoInfo b = TestVideos.h264WithAac(Path.of("b.mp4"));
    private final VideoInfo c = TestVideos.h264WithAac(Path.of("c.mp4"));
    private final EditorModel model = new EditorModel();

    private VideoInfo selectedVideo() {
        return model.selected().orElseThrow().video();
    }

    private List<VideoInfo> queued() {
        return model.queue().stream().map(QueueItem::video).toList();
    }

    @Test
    void replacingSelectsTheFirstAndKeepsTheQueueWhenThereIsNothingNew() {
        model.replaceQueue(List.of(a, b));
        assertEquals(a, selectedVideo());
        assertEquals(a, model.video().orElseThrow());

        model.replaceQueue(List.of());
        assertEquals(List.of(a, b), queued());
    }

    @Test
    void addingSkipsFilesAlreadyQueuedAndKeepsTheSelection() {
        model.addToQueue(List.of(a));
        model.addToQueue(List.of(a, b, b));

        assertEquals(List.of(a, b), queued());
        assertEquals(a, selectedVideo());
    }

    @Test
    void removingTheSelectedVideoSelectsANeighbor() {
        model.replaceQueue(List.of(a, b, c));
        model.select(model.queue().get(1));

        model.remove(model.queue().get(1));
        assertEquals(c, selectedVideo());
        model.remove(model.queue().get(1));
        assertEquals(a, selectedVideo());
        model.remove(model.queue().get(0));

        assertTrue(model.selected().isEmpty());
        assertTrue(model.video().isEmpty());
    }

    @Test
    void clearingEmptiesTheQueueAndTheSelection() {
        model.replaceQueue(List.of(a, b, c));

        model.clearQueue();

        assertTrue(model.queue().isEmpty());
        assertTrue(model.selected().isEmpty());
        assertTrue(model.video().isEmpty());

        model.addToQueue(List.of(b));
        assertEquals(b, selectedVideo());
    }

    @Test
    void aNewItemSelectsTheWholeVideo() {
        model.replaceQueue(List.of(a));
        QueueItem item = model.queue().getFirst();

        assertEquals(0, item.range().startMs());
        assertEquals(a.durationMs(), item.range().endMs());
        assertEquals(false, item.isTrimmed());
    }
}
