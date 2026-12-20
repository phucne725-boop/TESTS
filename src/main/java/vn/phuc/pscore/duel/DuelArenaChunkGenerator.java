
package vn.phuc.pscore.duel;

import org.bukkit.block.Biome;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.generator.ChunkGenerator;

import java.util.Random;

/**
 * Flat, solid Duel terrain.
 *
 * Both arenas have one fixed surface level and explicitly disable caves,
 * terrain noise, structures, and vanilla feature generation.
 * Small biome-appropriate plants are placed on the same fixed surface level.
 */
public final class DuelArenaChunkGenerator extends ChunkGenerator {

    public static final int SURFACE_Y = 100;

    private static final int BEDROCK_Y = SURFACE_Y - 4;

    private final boolean desert;

    public DuelArenaChunkGenerator(boolean desert) {
        this.desert = desert;
    }

    @Override
    public ChunkData generateChunkData(
            World world,
            Random random,
            int chunkX,
            int chunkZ,
            BiomeGrid biome
    ) {
        ChunkData data = createChunkData(world);

        Biome biomeType = desert
                ? Biome.DESERT
                : Biome.PLAINS;

        Material subsurface = desert
                ? Material.SANDSTONE
                : Material.DIRT;

        Material surface = desert
                ? Material.SAND
                : Material.GRASS_BLOCK;

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                biome.setBiome(x, z, biomeType);

                data.setBlock(
                        x,
                        BEDROCK_Y,
                        z,
                        Material.BEDROCK
                );

                data.setBlock(
                        x,
                        BEDROCK_Y + 1,
                        z,
                        subsurface
                );

                data.setBlock(
                        x,
                        BEDROCK_Y + 2,
                        z,
                        subsurface
                );

                data.setBlock(
                        x,
                        BEDROCK_Y + 3,
                        z,
                        subsurface
                );

                data.setBlock(
                        x,
                        SURFACE_Y,
                        z,
                        surface
                );
            }
        }

        placeSurfaceDetails(data, random);

        return data;
    }

    private void placeSurfaceDetails(
            ChunkData data,
            Random random
    ) {
        for (int attempt = 0; attempt < 5; attempt++) {
            int x = 1 + random.nextInt(14);
            int z = 1 + random.nextInt(14);

            if (desert) {
                int choice = random.nextInt(5);

                if (choice == 0) {
                    data.setBlock(
                            x,
                            SURFACE_Y + 1,
                            z,
                            Material.DEAD_BUSH
                    );

                } else if (choice == 1) {
                    data.setBlock(
                            x,
                            SURFACE_Y + 1,
                            z,
                            Material.CACTUS
                    );

                    if (random.nextBoolean()) {
                        data.setBlock(
                                x,
                                SURFACE_Y + 2,
                                z,
                                Material.CACTUS
                        );
                    }
                }

            } else {
                Material plant = switch (random.nextInt(6)) {
                    case 0 -> Material.POPPY;
                    case 1 -> Material.DANDELION;
                    case 2 -> Material.OXEYE_DAISY;
                    case 3 -> Material.CORNFLOWER;
                    case 4 -> Material.AZURE_BLUET;
                    default -> Material.SHORT_GRASS;
                };

                data.setBlock(
                        x,
                        SURFACE_Y + 1,
                        z,
                        plant
                );
            }
        }
    }

    @Override
    public boolean shouldGenerateNoise() {
        return false;
    }

    @Override
    public boolean shouldGenerateSurface() {
        return false;
    }

    @Override
    public boolean shouldGenerateBedrock() {
        return false;
    }

    @Override
    public boolean shouldGenerateCaves() {
        return false;
    }

    @Override
    public boolean shouldGenerateDecorations() {
        return false;
    }

    @Override
    public boolean shouldGenerateMobs() {
        return false;
    }

    @Override
    public boolean shouldGenerateStructures() {
        return false;
    }
}
