package ru.citygrid.terrain;

import ru.citygrid.planner.DistrictType;
import ru.citygrid.planner.StructurePlacement;

public final class StructureTerrainValidatorSelfTest {
    public static void main(String[] args) {
        StructurePlacement p = new StructurePlacement(1, "test:house", "testmod",
                -8, 12, 0, 8, 6, 8, DistrictType.RESIDENTIAL, 42L);
        var level = StructureTerrainValidator.validate(p, (x, z) -> 70, 2, 2);
        if (!level.accepted() || level.anchorY() != 70 || level.relief() != 0)
            throw new AssertionError("Flat terrain should be accepted");
        var slope = StructureTerrainValidator.validate(p, (x, z) -> x < -4 ? 70 : 76, 2, 2);
        if (slope.accepted() || slope.relief() != 6)
            throw new AssertionError("Steep terrain should be rejected");
        if (slope.sampleCount() < 4) throw new AssertionError("Expected multiple footprint samples");
        boolean rejected = false;
        try { StructureTerrainValidator.validate(p, (x, z) -> 70, 0, 2); }
        catch (IllegalArgumentException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Invalid stride must be rejected");
        System.out.println("StructureTerrainValidatorSelfTest: PASS; relief=" + slope.relief());
    }
}
