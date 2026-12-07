package com.flowforge.etl.api.upload;

import java.util.Optional;

/**
 * Finds a Cash file that was already loaded with the same content, so the API can refuse a
 * duplicate upload straight away instead of queueing an execution that will fail.
 *
 * <p>This is a fast path for the user, not the guarantee: two identical uploads sent at the
 * same moment both pass it, and the unique index on the content hash in load control then
 * rejects the second one inside the worker's load transaction.</p>
 */
@FunctionalInterface
public interface LoadedFileLookup {

    LoadedFileLookup NONE = sha256 -> Optional.empty();

    /** @return the identifier of the loaded file with this content, if there is one */
    Optional<String> findSourceFileByContentSha256(String contentSha256);
}
