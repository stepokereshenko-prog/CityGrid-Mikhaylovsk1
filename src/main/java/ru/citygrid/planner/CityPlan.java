package ru.citygrid.planner;

import java.util.List;

public record CityPlan(
        long worldSeed,
        int centerX,
        int centerZ,
        int citySize,
        int blockSize,
        int roadWidth,
        int plazaSize,
        List<Lot> lots
) {
    public CityPlan {
        lots = List.copyOf(lots);
    }
}
