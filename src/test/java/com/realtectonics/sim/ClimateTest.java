package com.realtectonics.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ClimateTest {
    @Test
    void mountainsCastRainShadowsAndPolesAreCold() {
        int w = 256, h = 128;
        Planet p = new Planet(w, h, 8, 1);
        // Hand-built world: open ocean, one continent from x=100 to 200 with a ridge at x=120.
        for (int g = 0; g < w * h; g++) {
            int x = g % w;
            p.height[g] = x < 100 || x >= 200 ? Planet.OCEAN : x >= 118 && x <= 122 ? Planet.MAX_CRUST : Planet.CONTINENT;
        }
        Climate c = new Climate(p);

        int y = (int) Math.round((1 - Math.sin(Math.toRadians(45))) / 2 * h); // 45°N: westerlies, the west side is windward
        float windward = c.precipitation[115 + y * w], leeward = c.precipitation[130 + y * w];
        assertTrue(windward > 3 * leeward, "no rain shadow: windward " + windward + " leeward " + leeward);
        assertTrue(c.temperature[10 + (h / 2) * w] > c.temperature[10] + 30, "equator should be far warmer than the pole");

        // 55°N: the drift and the westerlies keep the west coast mild; deep inland the winters win (Norway vs Siberia).
        int north = (int) Math.round((1 - Math.sin(Math.toRadians(55))) / 2 * h);
        float coast = c.temperature[101 + north * w], inland = c.temperature[180 + north * w];
        assertTrue(coast > inland + 4, "no maritime climate: coast " + coast + " inland " + inland);
    }

    @Test
    void theFluidWindsBringASummerMonsoonAndDryTheSubtropicsWestCoasts() {
        int w = 1024, h = 512;
        Planet p = new Planet(w, h, 8, 1);
        // a continent from 10°N to 60°N over a tropical sea, like Asia
        for (int g = 0; g < w * h; g++) {
            double lat = Climate.latitude(g / w, h);
            p.height[g] = g % w >= 300 && g % w < 700 && lat > 10 && lat < 60 ? Planet.CONTINENT : Planet.OCEAN;
        }
        Climate c = new Climate(p);
        int monsoon = 500 + (int) Math.round((1 - Math.sin(Math.toRadians(14))) / 2 * h) * w, desert = 330 + (int) Math.round((1 - Math.sin(Math.toRadians(27))) / 2 * h) * w;
        assertTrue(c.summerRain[monsoon] > 0.75, "no summer monsoon: " + c.summerRain[monsoon]);
        assertTrue(c.precipitation[monsoon] > 2 * c.precipitation[desert], "monsoon coast " + c.precipitation[monsoon] + " mm, desert " + c.precipitation[desert]);
        for (int g = 0; g < w * h; g++) assertTrue(c.precipitation[g] >= 0 && c.precipitation[g] < 15000, "rain " + c.precipitation[g] + " at " + g); // false for NaN too
    }

    @Test
    void aCoastalWallInTheTradesRainsNoMoreThanEarthsWettestPlaces() {
        int w = 1024, h = 512;
        Planet p = new Planet(w, h, 8, 1);
        // the trades blow west onto a short one-cell wall on the east coast (seed 777's 8 km wall out of the sea had ~33,000 mm)
        for (int g = 0; g < w * h; g++) {
            int x = g % w, y = g / w;
            p.height[g] = x < 400 || x >= 800 ? Planet.OCEAN : x == 799 && Math.abs(y - h / 2) < 8 ? Planet.MAX_CRUST : Planet.CONTINENT;
        }
        Climate c = new Climate(p);
        float wettest = 0;
        for (int g = 0; g < w * h; g++) if (p.height[g] >= Planet.SEA_LEVEL) wettest = Math.max(wettest, c.precipitation[g]);
        assertTrue(wettest < 15000, "orographic rain past Earth's record (~12,000 mm): " + wettest);
    }
}
