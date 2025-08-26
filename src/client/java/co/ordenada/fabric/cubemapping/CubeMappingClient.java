/**
 * Cube Mapping - Fabric Mod  © 2025 by David Waster is licensed under CC BY-NC-SA 4.0.
 * To view a copy of this license, visit https://creativecommons.org/licenses/by-nc-sa/4.0/
 */
package co.ordenada.fabric.cubemapping;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;

import java.io.File;
import java.util.Objects;

public class CubeMappingClient implements ClientModInitializer {
    private enum Status {
        STOPPED,
        NEXT_CAPTURE,
        RUNNING,
        SAVING
    }

    private static final float[][] DIRECTIONS = {
            {0f, 0f}, // S
            {90f, 0f}, // W
            {180f, 0f}, // N
            {270f, 0f}, // E
            {0f, -90f}, // T
            {0f, 90f}, // B
    };

    private Status status = Status.STOPPED;
    private int delayTick = 0;
    private int index = 0;
    private File gameDirectory;

    private float lastYaw = 0;
    private float lastPitch = 0;
    private int lastWindowX;
    private int lastWindowY;
    private Integer lastPOV = null;

    @Override
    public void onInitializeClient() {
        // This entrypoint is suitable for setting up client-specific logic, such as rendering.
        ClientCommandRegistrationCallback.EVENT.register(((commandDispatcher, commandRegistryAccess) -> {
            commandDispatcher.register(ClientCommandManager.literal("cube-capture").executes(this::runCapture));
        }));

        ClientTickEvents.END_CLIENT_TICK.register(minecraftClient -> {
            if (minecraftClient.player == null) {
                return;
            }

            if (delayTick > 0) {
                delayTick--;
                return;
            }

            switch (status) {
                case STOPPED, SAVING -> {}
                case NEXT_CAPTURE -> {
                    float yaw = DIRECTIONS[index][0];
                    float pitch = DIRECTIONS[index][1];

                    minecraftClient.player.setYaw(yaw);
                    minecraftClient.player.setPitch(pitch);

                    status = Status.RUNNING;
                    delayTick = 5;
                }
                case RUNNING -> {
                    status = Status.SAVING;

                    ScreenshotRecorder.saveScreenshot(
                            gameDirectory,
                            "panorama_%d.png".formatted(index),
                            minecraftClient.getFramebuffer(),
                            1,
                            (message) -> {
                                CubeMapping.LOGGER.info("Capture. {}", message.getString());
                                index++;

                                if (index >= DIRECTIONS.length) {
                                    index = 0;
                                    status = Status.STOPPED;

                                    finishCapture();
                                } else {
                                    status = Status.NEXT_CAPTURE;
                                }
                            }
                    );
                }
            }
        });
    }

    private int runCapture(CommandContext<FabricClientCommandSource> fabricClientCommandSourceCommandContext) {
        MinecraftClient minecraftClient = MinecraftClient.getInstance();
        if (minecraftClient.player == null) {
            return 0;
        }

        gameDirectory = new File(minecraftClient.runDirectory, CubeMapping.MOD_ID);
        if (!gameDirectory.exists()) {
            boolean created = gameDirectory.mkdirs();
            if (!created) {
                CubeMapping.LOGGER.warn("Cannot create the file: {}", gameDirectory);
                return 0;
            }
        }

        // Save the yaw/pitch values
        lastYaw = minecraftClient.player.getYaw();
        lastPitch = minecraftClient.player.getPitch();

        // Save the window dimensions
        lastWindowX = minecraftClient.getWindow().getWidth();
        lastWindowY = minecraftClient.getWindow().getHeight();
        minecraftClient.getWindow().setWindowedSize(1024, 1024);

        // Save the POV
        lastPOV = minecraftClient.options.getFov().getValue();
        minecraftClient.options.getFov().setValue(81); // ≈81.17°

        minecraftClient.options.hudHidden = true;

        index = 0;
        status = Status.NEXT_CAPTURE; // Start the loop in the next tick
        return Command.SINGLE_SUCCESS;
    }

    private void finishCapture() {
        MinecraftClient minecraftClient = MinecraftClient.getInstance();

        // Restore the window dimensions
        minecraftClient.getWindow().setWindowedSize(lastWindowX, lastWindowY);

        // Restore the FOV
        minecraftClient.options.getFov().setValue(lastPOV);

        minecraftClient.options.hudHidden = false;

		Objects.requireNonNull(minecraftClient.player, "Finished capture but the player object is null");

        // Restore the yaw/pitch values
        minecraftClient.player.setYaw(lastYaw);
        minecraftClient.player.setPitch(lastPitch);
    }
}