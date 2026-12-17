package ru.citygrid.planner;

import java.util.HashSet;
import java.util.Set;

public final class SbmYardSelfTest {
    public static void main(String[] args) {
        Lot park = new Lot(10, 0, 0, 48, 48, DistrictType.GREEN_BUFFER, 0, 10L);
        var courtyard = SbmYardPlanner.greenCourtyard(park, 64);
        if (courtyard.size() < 20) throw new AssertionError("Courtyard dressing unexpectedly sparse");
        if (courtyard.stream().noneMatch(p -> p.blockId().equals("sbm:metal_zabor")))
            throw new AssertionError("Courtyard fence missing");
        if (courtyard.stream().noneMatch(p -> p.blockId().equals("sbm:skamya")))
            throw new AssertionError("Courtyard benches missing");
        if (courtyard.stream().anyMatch(p -> p.y() != 64))
            throw new AssertionError("Ground height offset was not preserved");

        Lot garages = new Lot(11, 100, 100, 180, 180, DistrictType.GARAGE_STORAGE, 0, 11L);
        var yard = SbmYardPlanner.garageYard(garages, 70);
        if (yard.size() < 100) throw new AssertionError("Garage yard apron/fence missing");
        if (yard.stream().noneMatch(p -> p.blockId().equals("sbm:asfalt_1")))
            throw new AssertionError("Garage asphalt apron missing");
        if (yard.stream().noneMatch(p -> p.role().equals("garage_yard_fence")))
            throw new AssertionError("Garage yard fence missing");

        Set<String> ids = new HashSet<>();
        courtyard.forEach(p -> ids.add(p.blockId()));
        if (!ids.contains("sbm:fonarstolb") || !ids.contains("sbm:musornykonteyner"))
            throw new AssertionError("Courtyard lights or waste point missing");
        System.out.println("SbmYardSelfTest: PASS; courtyard=" + courtyard.size() + "; garageYard=" + yard.size());
    }
}
