package com.tlmpersonal.tlmpersonaldimension.worldgen;

import com.tlmpersonal.tlmpersonaldimension.Touhoulittlemaidpersonaldimension;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * The single template piece (ocean_shrine.nbt) of an OceanShrineStructure.
 *
 * <p>No rotation, no mirror: the template is exactly as wide as vanilla allows around a structure start (see
 * OceanShrineStructure), so it can't be turned. The template only contains the real blocks (no air, no sea water),
 * so placing it never carves the ocean; blocks that land in water are waterlogged automatically by the template system.
 * Vanilla places a piece one chunk at a time, so the whole 17x16-chunk shrine is built as its chunks generate.
 */
public class OceanShrinePiece extends TemplateStructurePiece {

    public OceanShrinePiece(StructureTemplateManager templateManager, ResourceLocation templateId, BlockPos pos) {
        super(
                Touhoulittlemaidpersonaldimension.OCEAN_SHRINE_PIECE.get(),
                0,
                templateManager,
                templateId,
                templateId.toString(),
                makeSettings(),
                pos
        );
    }

    /** Deserialization constructor used when loading the structure piece from disk. */
    public OceanShrinePiece(StructureTemplateManager templateManager, CompoundTag tag) {
        super(
                Touhoulittlemaidpersonaldimension.OCEAN_SHRINE_PIECE.get(),
                tag,
                templateManager,
                id -> makeSettings()
        );
    }

    private static StructurePlaceSettings makeSettings() {
        return new StructurePlaceSettings().setIgnoreEntities(true);
    }

    @Override
    protected void handleDataMarker(
            String marker,
            BlockPos pos,
            ServerLevelAccessor level,
            RandomSource random,
            BoundingBox box) {
        // No data markers in ocean_shrine.nbt.
    }
}
