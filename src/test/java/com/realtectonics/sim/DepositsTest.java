package com.realtectonics.sim;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DepositsTest {
    /** Format 169: stained rock lies only in its field's own beds, never at the surface, and copper and zinc fields hold no ore. */
    @Test
    void stainFollowsTheBeds() {
        for (Deposits.Ore bed : new Deposits.Ore[]{Deposits.Ore.IRON, Deposits.Ore.COPPER, Deposits.Ore.ZINC, Deposits.Ore.LAPIS, Deposits.Ore.COAL}) {
            Deposits.Lode l = new Deposits.Lode(bed, 1, 0, Float.MAX_VALUE, 0, false, 0);
            int stained = 0;
            for (int hash = 0; hash < 4096; hash++) {
                Deposits.Ore s = Deposits.stain(l, 20, 90, hash);
                assertEquals(bed != Deposits.Ore.COAL && Deposits.bed(bed, hash) ? bed : Deposits.Ore.NONE, s);
                if (s != Deposits.Ore.NONE) stained++;
                assertEquals(Deposits.Ore.NONE, Deposits.stain(l, 90, 90, hash));
                if (bed == Deposits.Ore.COPPER || bed == Deposits.Ore.ZINC) assertEquals(Deposits.Ore.NONE, Deposits.ore(l, 20, 90, hash, 0));
            }
            assertEquals(bed != Deposits.Ore.COAL, stained > 0);
        }
        Deposits.Lode vein = new Deposits.Lode(Deposits.Ore.NONE, 1, 0, Float.MAX_VALUE, 0, true, 0);
        assertEquals(Deposits.Ore.GOLD, Deposits.stain(vein, 80, 90, 5));
        assertEquals(Deposits.Ore.NONE, Deposits.stain(vein, 80 - Deposits.VEIN_DEPTH, 90, 5));
    }
}
