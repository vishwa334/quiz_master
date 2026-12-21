package com.project.quizmasterbackend.dto;

import java.util.List;

/** Cursor page: pass nextCursor back as "cursor" to get the next page; null means no more items. */
public record CursorPage<T>(List<T> items, Long nextCursor) {
}
