package com.urlcustomdiscs.pack;

/**
 * A pack players can download.
 *
 * @param sha1      hash sent to players, so they only download a changed pack.
 * @param hosting   how it is hosted.
 * @param publicUrl download URL for php-upload and copy; null for the built-in server,
 *                  whose URL depends on the address each player used to join.
 */
public record PublishedPack(String sha1, PackHosting hosting, String publicUrl) {
}
