package com.ct.attachment;

/**
 * A checked upload already written to {@link FileStorage}: its key, the cleaned name shown to people, the
 * type read from its bytes, and its size. The caller makes the {@link Attachment} row from it.
 */
record StoredFile(String key, String name, String type, long size) {
}
