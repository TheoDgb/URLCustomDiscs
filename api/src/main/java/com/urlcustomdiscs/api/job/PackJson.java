package com.urlcustomdiscs.api.job;

import com.google.gson.JsonNull;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.urlcustomdiscs.api.db.ServerRecord;
import com.urlcustomdiscs.api.storage.PackStorage;

/** How a stored pack is described to the plugin, in job results and in GET /v3/servers/me. */
public final class PackJson {

    private PackJson() {
    }

    /** {@code {"url", "sha1", "size"}}, or null when there is no pack yet. */
    public static JsonElement java(ServerRecord.StoredPack pack, PackStorage storage) {
        if (pack == null) {
            return JsonNull.INSTANCE;
        }
        JsonObject json = new JsonObject();
        json.addProperty("url", storage.publicUrl(pack.key()));
        json.addProperty("sha1", pack.fingerprint());
        json.addProperty("size", pack.size());
        return json;
    }

    /** {@code {"url", "version", "size"}}, or null when the server has no Bedrock pack. */
    public static JsonElement bedrock(ServerRecord.StoredPack pack, PackStorage storage) {
        if (pack == null) {
            return JsonNull.INSTANCE;
        }
        JsonObject json = new JsonObject();
        json.addProperty("url", storage.publicUrl(pack.key()));
        json.addProperty("version", Integer.parseInt(pack.fingerprint()));
        json.addProperty("size", pack.size());
        return json;
    }
}
