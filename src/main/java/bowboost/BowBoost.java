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
    private boolean enabled = false;
    private boolean useWasDown = false;
    private static final float[] TRY_ANGLES = {83, 85, 87, 89, 81, 79, 77};
    private int nextAngle = 0;
    private int waiting = 0;       // ticks left to see if the arrow hits you

    @Override
    public void onInitializeClient() {
        loadSettings();
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autobowboost.boost", InputConstants.Type.KEYSYM,
                InputConstants.KEY_G, KeyMapping.Category.MISC));
        KeyMapping up = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autobowboost.angleup", InputConstants.Type.KEYSYM,
                InputConstants.KEY_UP, KeyMapping.Category.MISC));
        KeyMapping down = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.autobowboost.angledown", InputConstants.Type.KEYSYM,
                InputConstants.KEY_DOWN, KeyMapping.Category.MISC));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            boolean pressed = false;
            while (key.consumeClick()) pressed = true;
            while (up.consumeClick()) changeAngle(client, 1);
            while (down.consumeClick()) changeAngle(client, -1);
            run(client, pressed);
        });
    }

    private void run(Minecraft client, boolean pressed) {
        if (client.player == null) {
            tick = -1;
            useWasDown = false;
            return;
        }
        if (pressed && client.screen == null) {
            enabled = !enabled;
            client.player.displayClientMessage(
                    Component.literal(enabled ? "Bow Boost On" : "Bow Boost Off"), true);
        }
        if (waiting > 0) checkHit(client);
        if (tick < 0) {
            boolean useDown = client.options.keyUse.isDown();
            boolean justPressed = useDown && !useWasDown;
            useWasDown = useDown;
            if (enabled && justPressed && client.screen == null
                    && client.player.getMainHandItem().is(Items.BOW)
                    && client.player.isSprinting() && client.player.onGround()
                    && !client.player.isUsingItem()) {
                // Hold the draw back for one tick so the sprint jump happens first
                client.options.keyUse.setDown(false);
                while (client.options.keyUse.consumeClick()) { }
                tick = 0;
                waiting = 0;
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
        if (tick >= releaseTick + 2) {
            finish(client);
            waiting = 60;
        }
    }

    private void checkHit(Minecraft client) {
        if (client.player.hurtTime > 0) {
            waiting = 0;
            client.player.displayClientMessage(
                    Component.literal("Boost hit at angle " + Math.round(angle)), true);
            return;
        }
        // Drawing the bow stops your sprint, so start it again to keep up with the arrow
        if (client.options.keyUp.isDown()) client.player.setSprinting(true);
        if (--waiting == 0) {
            float next = TRY_ANGLES[nextAngle++ % TRY_ANGLES.length];
            if (next == angle) next = TRY_ANGLES[nextAngle++ % TRY_ANGLES.length];
            changeAngle(client, next - angle);
        }
    }

    private void changeAngle(Minecraft client, float amount) {
        angle = Math.max(0, Math.min(90, angle + amount));
        if (client.player != null) {
            client.player.displayClientMessage(
                    Component.literal("Bow Boost angle: " + Math.round(angle)), true);
        }
        Path file = FabricLoader.getInstance().getConfigDir().resolve("autobowboost.properties");
        try {
            Files.writeString(file, "angle=" + angle + "\nreleaseTick=" + releaseTick + "\n");
        } catch (IOException e) {
            System.err.println("Auto Bow Boost: could not save settings");
        }
    }

    private void finish(Minecraft client) {
        client.options.keyJump.setDown(false);
        client.options.keyUse.setDown(false);
        client.player.setXRot(oldPitch);
        useWasDown = false;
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
