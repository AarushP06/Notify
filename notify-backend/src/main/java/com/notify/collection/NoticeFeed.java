package com.notify.collection;

import java.util.List;

/** NTF-48: reads the notices a source currently publishes. */
public interface NoticeFeed {

    /** @throws NoticeFeedException when the source cannot be read */
    List<CollectedNotice> fetch(ObituarySource source);
}
