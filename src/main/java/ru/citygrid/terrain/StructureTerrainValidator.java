package ru.citygrid.terrain;

import ru.citygrid.planner.StructurePlacement;

import java.util.Objects;
import java.util.function.IntBinaryOperator;

/** Checks natural surface relief under a proposed structure footprint without flattening terrain. */
public final class StructureTerrainValidator {
    private StructureTerrainValidator() { }

    public record Result(boolean accepted, int anchorY, int minY, int maxY,
                         int relief, int sampleCount, int maximumAllowedRelief) { }

    public static Result validate(StructurePlacement placement, IntBinaryOperator naturalSurfaceY,
                                  int sampleStride, int maximumAllowedRelief) {
        Objects.requireNonNull(placement, "placement");
        Objects.requireNonNull(naturalSurfaceY, "naturalSurfaceY");
        if (sampleStride <= 0 || maximumAllowedRelief < 0)
            throw new IllegalArgumentException("sampleStride must be positive and maximumAllowedRelief non-negative");
        NaturalTerrainFit fit = NaturalTerrainFit.sampleFootprint(naturalSurfaceY,
                placement.originX(), placement.originZ(), placement.footprintWidth(),
                placement.footprintDepth(), sampleStride);
        return new Result(fit.isNearlyLevel(maximumAllowedRelief), fit.anchorY(), fit.minY(),
                fit.maxY(), fit.relief(), fit.sampleCount(), maximumAllowedRelief);
    }
}
