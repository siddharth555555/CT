package com.ct.attachment;

import java.io.InputStream;

/**
 * Where attachment bytes live. {@link LocalFileStorage} (a folder) for local runs and
 * {@link S3FileStorage} (any S3-compatible bucket) for hosting, picked by {@code app.storage.type}.
 * Files are never deleted: removing an attachment only hides its row.
 */
public interface FileStorage {

    /** Stores the bytes under a key the app generated (never user input). */
    void put(String key, byte[] bytes, String contentType);

    /** Opens a stored file; the caller closes the stream. */
    InputStream open(String key);
}
