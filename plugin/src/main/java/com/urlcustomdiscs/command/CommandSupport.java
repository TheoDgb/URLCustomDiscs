package com.urlcustomdiscs.command;

import com.urlcustomdiscs.disc.Disc;
import com.urlcustomdiscs.disc.DiscException;
import com.urlcustomdiscs.disc.DiscService;
import com.urlcustomdiscs.message.MessageKey;
import com.urlcustomdiscs.message.Messages;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Optional;

/** Small helpers shared by the commands, each sending the right error message when it fails. */
public final class CommandSupport {

    private final Messages messages;
    private final DiscService discs;

    public CommandSupport(Messages messages, DiscService discs) {
        this.messages = messages;
        this.discs = discs;
    }

    /** The player running the command, or empty after telling the sender it is players only. */
    public Optional<Player> player(CommandSourceStack source) {
        if (source.getExecutor() instanceof Player player) {
            return Optional.of(player);
        }
        messages.send(source.getSender(), MessageKey.ERROR_PLAYER_ONLY);
        return Optional.empty();
    }

    /** The disc with this name, or empty after telling the sender it does not exist. */
    public Optional<Disc> disc(CommandSender sender, String name) {
        Optional<Disc> disc = discs.findByName(name);
        if (disc.isEmpty()) {
            messages.send(sender, MessageKey.DISC_NOT_FOUND, Placeholder.unparsed("name", name));
        }
        return disc;
    }

    public void sendError(CommandSender sender, DiscException error) {
        MessageKey key = switch (error.reason()) {
            case INVALID_NAME -> MessageKey.ERROR_INVALID_NAME;
            case NO_FREE_SLOT -> MessageKey.ERROR_NO_FREE_SLOT;
        };
        messages.send(sender, key);
    }

    public void sendNotOwner(CommandSender sender, Disc disc) {
        messages.send(sender, MessageKey.ERROR_NOT_OWNER, Placeholder.unparsed("name", disc.displayName()));
    }
}
