package com.tlmpersonal.tlmpersonaldimension.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tlmpersonal.tlmpersonaldimension.Config;
import com.tlmpersonal.tlmpersonaldimension.Touhoulittlemaidpersonaldimension;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.Optional;

/**
 * The Ocean Shrine: a huge structure that floats on the sea surface, only in big stretches of open, deep water.
 *
 * <p>Registered the same way vanilla structures (mansion, monument, ...) are: a Structure type + a structure_set
 * (random_spread) + a biome tag, so {@code /locate structure touhoulittlemaidpersonaldimension:ocean_shrine} works.
 * Spacing is in data/.../worldgen/structure_set/ocean_shrines.json; the in-game config only has an on/off switch.
 *
 * <h3>Placement rules (all must hold, otherwise this candidate spot is skipped)</h3>
 * <ul>
 *   <li>Every sample point over the shrine footprint PLUS {@code terrain_clearance} blocks of margin is in a biome of the
 *       biome tag (ocean biomes; cherry_grove is in the tag so the fixed-biome Cherry dimension can qualify, because there
 *       the real water-depth test below is what decides).</li>
 *   <li>The ocean floor under every sample point is at least {@code min_water_depth} blocks below sea level. That
 *       rules out coasts, islands and shoals anywhere near the shrine, whatever the biome says.</li>
 *   <li>At the centre and corners the column really is water up to sea level with air above.</li>
 * </ul>
 *
 * <h3>Vertical placement</h3>
 * Layer 0 of ocean_shrine.nbt is the sea-surface layer (the top water block), so the template origin goes at
 * {@code seaLevel - 1}: the shrine sits ON the water, never sunken and never floating above it.
 *
 * <h3>Horizontal placement / the 17-chunk limit</h3>
 * Vanilla only links a structure to chunks within 8 chunks of its start chunk (ChunkGenerator#createReferences), so
 * nothing can be wider than 17 chunks (272 blocks) around the start chunk. The template is therefore 272 wide and is
 * aligned to that window (see {@link #fitAxis}). The rotation is fixed (NONE), because rotating would swap the axes.
 */
public class OceanShrineStructure extends Structure {
    public static final MapCodec<OceanShrineStructure> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            settingsCodec(instance),
            Codec.intRange(1, 128).optionalFieldOf("min_water_depth", 10).forGetter(s -> s.minWaterDepth),
            Codec.intRange(0, 256).optionalFieldOf("terrain_clearance", 24).forGetter(s -> s.terrainClearance)
    ).apply(instance, OceanShrineStructure::new));

    private static final ResourceLocation TEMPLATE_ID = Touhoulittlemaidpersonaldimension.id("ocean_shrine");
    /** Distance between sample points. Anything narrower than this (a tiny islet) could slip through, so keep it small. */
    private static final int SAMPLE_STEP = 16;
    /** Chunks on each side of the start chunk that vanilla still links to the structure. */
    private static final int REFERENCE_RADIUS_CHUNKS = 8;

    private static boolean warnedTooWide = false;

    private final int minWaterDepth;
    private final int terrainClearance;

    public OceanShrineStructure(Structure.StructureSettings settings, int minWaterDepth, int terrainClearance) {
        super(settings);
        this.minWaterDepth = minWaterDepth;
        this.terrainClearance = terrainClearance;
    }

    /** Factory used by the registry so the StructureType lambda can be typed. */
    public static StructureType<OceanShrineStructure> createType() {
        return () -> CODEC;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        try {
            if (!Config.OCEAN_SHRINE_SPAWN_ENABLED.get()) return Optional.empty();
        } catch (IllegalStateException e) {
            return Optional.empty(); // config not loaded yet
        }

        StructureTemplate template = ctx.structureTemplateManager().getOrCreate(TEMPLATE_ID);
        Vec3i size = template.getSize();
        if (size.getX() == 0 || size.getZ() == 0) return Optional.empty(); // template missing

        int maxSpan = (REFERENCE_RADIUS_CHUNKS * 2 + 1) * 16;
        if ((size.getX() > maxSpan || size.getZ() > maxSpan) && !warnedTooWide) {
            warnedTooWide = true;
            Touhoulittlemaidpersonaldimension.LOGGER.warn(
                    "ocean_shrine.nbt is {}x{} but vanilla can only generate {}x{} around a structure start; the outer edge will be cut off.",
                    size.getX(), size.getZ(), maxSpan, maxSpan);
        }

        ChunkGenerator generator = ctx.chunkGenerator();
        int seaLevel = generator.getSeaLevel();
        ChunkPos chunk = ctx.chunkPos();
        int x0 = fitAxis(chunk.getMinBlockX(), size.getX());
        int z0 = fitAxis(chunk.getMinBlockZ(), size.getZ());
        int x1 = x0 + size.getX() - 1;
        int z1 = z0 + size.getZ() - 1;

        // Area that must be open deep ocean: the whole footprint plus the clearance margin around it.
        int minX = x0 - this.terrainClearance;
        int minZ = z0 - this.terrainClearance;
        int maxX = x1 + this.terrainClearance;
        int maxZ = z1 + this.terrainClearance;

        if (!isOpenDeepOcean(ctx, generator, seaLevel, minX, minZ, maxX, maxZ)) return Optional.empty();

        // Centre + corners of the footprint: the column must really be water up to sea level, with air above it
        // (the shrine's first layer is the top water block, everything else stands above the sea).
        int[][] checks = {{(x0 + x1) / 2, (z0 + z1) / 2}, {x0, z0}, {x1, z0}, {x0, z1}, {x1, z1}};
        for (int[] c : checks) {
            NoiseColumn column = generator.getBaseColumn(c[0], c[1], ctx.heightAccessor(), ctx.randomState());
            if (!column.getBlock(seaLevel - 1).is(Blocks.WATER)) return Optional.empty();
            if (!column.getBlock(seaLevel).isAir()) return Optional.empty();
        }

        // Template layer 0 == the top water layer, so the origin is one below the surface (sea level 63 -> y 62).
        BlockPos origin = new BlockPos(x0, seaLevel - 1, z0);
        return Optional.of(new GenerationStub(origin, builder ->
                builder.addPiece(new OceanShrinePiece(ctx.structureTemplateManager(), TEMPLATE_ID, origin))));
    }

    /**
     * Start of the template along one axis, kept inside the window of chunks that vanilla still links to the start chunk
     * ({@code chunkMin - 8 chunks} .. {@code chunkMin + 9 chunks}), and centred on the start chunk when there is room.
     */
    private static int fitAxis(int chunkMin, int size) {
        int lo = chunkMin - REFERENCE_RADIUS_CHUNKS * 16;
        int hi = chunkMin + (REFERENCE_RADIUS_CHUNKS + 1) * 16 - size;
        int centred = chunkMin + 8 - size / 2;
        if (hi < lo) return lo; // too wide for the window: start at the window edge
        return Math.max(lo, Math.min(centred, hi));
    }

    /** Grid check over the rectangle: right biome and deep enough water at every sample. Centre first to fail fast. */
    private boolean isOpenDeepOcean(GenerationContext ctx, ChunkGenerator generator, int seaLevel,
                                    int minX, int minZ, int maxX, int maxZ) {
        BiomeSource biomeSource = ctx.biomeSource();
        Climate.Sampler sampler = ctx.randomState().sampler();
        if (!isDeepOceanColumn(ctx, generator, biomeSource, sampler, seaLevel, (minX + maxX) / 2, (minZ + maxZ) / 2)) {
            return false;
        }
        for (int x = minX; x <= maxX + SAMPLE_STEP - 1; x += SAMPLE_STEP) {
            int sx = Math.min(x, maxX);
            for (int z = minZ; z <= maxZ + SAMPLE_STEP - 1; z += SAMPLE_STEP) {
                int sz = Math.min(z, maxZ);
                if (!isDeepOceanColumn(ctx, generator, biomeSource, sampler, seaLevel, sx, sz)) return false;
            }
        }
        return true;
    }

    private boolean isDeepOceanColumn(GenerationContext ctx, ChunkGenerator generator, BiomeSource biomeSource,
                                      Climate.Sampler sampler, int seaLevel, int x, int z) {
        Holder<Biome> biome = biomeSource.getNoiseBiome(
                QuartPos.fromBlock(x), QuartPos.fromBlock(seaLevel), QuartPos.fromBlock(z), sampler);
        if (!this.biomes().contains(biome)) return false;
        // OCEAN_FLOOR_WG = first free block above the sea floor, so the water is (seaLevel - floor) blocks deep.
        int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
        return floor <= seaLevel - this.minWaterDepth;
    }

    @Override
    public StructureType<?> type() {
        return Touhoulittlemaidpersonaldimension.OCEAN_SHRINE_STRUCTURE.get();
    }
}
