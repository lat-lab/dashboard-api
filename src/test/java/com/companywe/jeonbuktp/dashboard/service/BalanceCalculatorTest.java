package com.companywe.jeonbuktp.dashboard.service;

import com.companywe.jeonbuktp.dashboard.config.Re100Properties.SupplyBasis;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BalanceCalculatorTest {

    @Test
    void RE_공급은_발전소_공급의_42퍼센트이고_수전은_집합수요에서_그만큼을_뺀_값이다() {
        Double reSupply = BalanceCalculator.reSupply(SupplyBasis.GENERATION, 0.42, 1000.0, 1680.0);
        assertEquals(420.0, reSupply, 0.001);
        assertEquals(1260.0, BalanceCalculator.grid(1680.0, reSupply), 0.001);
        assertEquals(25.0, BalanceCalculator.reRate(1680.0, reSupply), 0.001);
    }

    @Test
    void 기준을_집합수요로_바꾸면_RE_충당률이_42퍼센트로_고정된다() {
        Double reSupply = BalanceCalculator.reSupply(SupplyBasis.DEMAND, 0.42, 18.4, 938.0);
        assertEquals(393.96, reSupply, 0.001);
        assertEquals(544.04, BalanceCalculator.grid(938.0, reSupply), 0.001);
        assertEquals(42.0, BalanceCalculator.reRate(938.0, reSupply), 0.001);
    }

    @Test
    void 밤처럼_발전이_없으면_수전이_집합수요와_같다() {
        Double reSupply = BalanceCalculator.reSupply(SupplyBasis.GENERATION, 0.42, 0.0, 200.0);
        assertEquals(0.0, reSupply, 0.001);
        assertEquals(200.0, BalanceCalculator.grid(200.0, reSupply), 0.001);
        assertEquals(0.0, BalanceCalculator.reRate(200.0, reSupply), 0.001);
    }

    @Test
    void RE_공급이_수요보다_커도_수전은_0_아래로_내려가지_않는다() {
        assertEquals(0.0, BalanceCalculator.grid(100.0, 420.0), 0.001);
    }

    @Test
    void 값이_없으면_결과도_없다() {
        assertNull(BalanceCalculator.reSupply(SupplyBasis.GENERATION, 0.42, null, 100.0));
        assertNull(BalanceCalculator.grid(null, 10.0));
        assertNull(BalanceCalculator.reRate(null, 10.0));
        assertNull(BalanceCalculator.reRate(0.0, 10.0));
        // 발전 값만 빠진 구간은 수요 전체를 수전으로 본다
        assertEquals(100.0, BalanceCalculator.grid(100.0, null), 0.001);
    }
}
