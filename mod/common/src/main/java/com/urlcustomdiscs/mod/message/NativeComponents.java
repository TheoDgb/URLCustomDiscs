package com.urlcustomdiscs.mod.message;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

/** Adventure components (MiniMessage output) to Minecraft components, through their shared JSON format. */
public final class NativeComponents {

    private static final GsonComponentSerializer GSON = GsonComponentSerializer.gson();

    private NativeComponents() {
    }

    public static Component toNative(net.kyori.adventure.text.Component component) {
        JsonElement json = GSON.serializeToTree(component);
        return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, json)
                .result()
                .orElseGet(() -> Component.literal(net.kyori.adventure.text.serializer.json.JSONComponentSerializer.json()
                        .serialize(component)));
    }
}
