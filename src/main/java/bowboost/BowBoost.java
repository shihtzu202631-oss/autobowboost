package bowboost;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

public class BowBoost implements ClientModInitializer {
    private float angle = 75;      // degrees above the horizon
    private int releaseTick = 7;   // ticks after the jump (20 ticks = 1 second)
    private int tick = -1;         // -1 means idle
    private float oldPitch;

    @Override
    public void onInitializeClient() {
        loadSettings();
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autobowboost.boost", InputConstants.Type.KEYSYM,
                InputConstants.KEY_G, KeyMapping.Category.MISC));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            boolean pressed = false;
            while (key.consumeClick()) pressed = true;
            run(client, pressed);
        });
    }

    private void run(Minecraft client, boolean pressed) {
        if (client.player == null) {
            tick = -1;
            return;
        }
        if (tick < 0) {
            if (pressed && client.screen == null) {
                String problem = null;
                if (!client.player.getMainHandItem().is(Items.BOW)) problem = "hold a bow in your main hand";
                else if (!client.player.isSprinting()) problem = "start sprinting first";
                else if (!client.player.onGround()) problem = "be on the ground";
                else if (client.player.isUsingItem()) problem = "stop drawing the bow first";
                if (problem != null) {
                    client.player.displayClientMessage(Component.literal("Bow Boost: " + problem), true);
                    return;
                }
                tick = 0;
                client.player.displayClientMessage(Component.literal("Bow Boost On"), true);
                oldPitch = client.player.getXRot();
                client.player.setXRot(-angle);
                client.options.keyJump.setDown(true);
            }
            return;
        }
        tick++;
        // Stop if a menu opens or the bow is put away
        if (client.screen != null || !client.player.getMainHandItem().is(Items.BOW)) {
            finish(client);
            return;
        }
        if (tick == 1) {
            client.options.keyJump.setDown(false);
            client.options.keyUse.setDown(true);    // start drawing
        }
        if (tick < releaseTick) client.player.setXRot(-angle);
        if (tick == releaseTick) client.options.keyUse.setDown(false); // shoot
        if (tick >= releaseTick + 2) finish(client);
    }

    private void finish(Minecraft client) {
        client.options.keyJump.setDown(false);
        client.options.keyUse.setDown(false);
        client.player.setXRot(oldPitch);
        tick = -1;
    }

    private void loadSettings() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("autobowboost.properties");
        try {
            if (!Files.exists(file)) {
                Files.writeString(file, "angle=75\nreleaseTick=7\n");
                return;
            }
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(file)) {
                p.load(r);
            }
            angle = Math.max(0, Math.min(90, Float.parseFloat(p.getProperty("angle", "75").trim())));
            releaseTick = Math.max(5, Math.min(30, Integer.parseInt(p.getProperty("releaseTick", "7").trim())));
        } catch (IOException | NumberFormatException e) {
            System.err.println("Auto Bow Boost: bad settings file, using defaults");
        }
    }
}
