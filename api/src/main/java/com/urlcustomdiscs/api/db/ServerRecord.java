package com.urlcustomdiscs.api.db;

import java.time.Instant;

/**
 * A Minecraft server registered with the API, and the packs it has in storage.
 *
 * @param id             database id, never shown.
 * @param publicId       random id used in pack URLs (the token itself stays secret).
 * @param plan           plan name from config.json.
 * @param javaPack       null before the first job.
 * @param bedrockPack    null if the server has no Bedrock pack (anymore).
 * @param bedrockHash    content hash of the last Bedrock build, kept when the pack is removed.
 * @param bedrockVersion manifest version of the last Bedrock build, only goes up.
 * @param linkCode       readable public code of this server (UCD-XXXX-XXXX), for premium move and support; null until asked.
 * @param discCount      discs in the current packs.
 * @param subscription   the Ko-fi membership linked to this server, or null.
 */
public record ServerRecord(long id, String publicId, String plan, Instant createdAt, Instant lastUsedAt,
                           StoredPack javaPack, StoredPack bedrockPack, String bedrockHash, int bedrockVersion,
                           String linkCode, int discCount, Subscription subscription) {

    /** @param paidUntil the plan applies until then. */
    public record Subscription(String plan, Instant paidUntil) {
        public boolean isActive(Instant now) {
            return paidUntil.isAfter(now);
        }
    }

    /** The plan in force: an active membership, otherwise the server's own plan (free, or set by the admin). */
    public String effectivePlan(Instant now) {
        return subscription != null && subscription.isActive(now) ? subscription.plan() : plan;
    }

    /** @param key storage key; @param fingerprint SHA-1 for the Java pack, version for Bedrock. */
    public record StoredPack(String key, String fingerprint, long size) {
    }

    public long storedBytes() {
        return (javaPack == null ? 0 : javaPack.size()) + (bedrockPack == null ? 0 : bedrockPack.size());
    }
}
