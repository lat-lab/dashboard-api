package com.companywe.jeonbuktp.dashboard.service;

import com.companywe.jeonbuktp.dashboard.config.Re100Properties.SupplyBasis;

/**
 * 수급 밸런스 계산. 실제 중계거래가 없어 RE 공급을 정해진 비율(42%)로 잡는다.
 * <pre>
 *   RE 공급   = 발전소 공급 × 비율          (기준이 DEMAND 이면 산단 집합수요 × 비율)
 *   수전      = 산단 집합수요 − RE 공급      (0 보다 작아지지 않는다)
 *   역송      = 0
 *   RE 충당률 = RE 공급 ÷ 산단 집합수요 × 100
 * </pre>
 * kW 와 kWh 에 같은 식을 쓴다. 값이 없으면(null) 결과도 없다.
 */
public final class BalanceCalculator {
    /** 역송은 없는 것으로 고정한다 */
    public static final double REVERSE = 0.0;

    private BalanceCalculator() {
    }

    public static Double reSupply(SupplyBasis basis, double ratio, Double generation, Double demand) {
        Double base = basis == SupplyBasis.DEMAND ? demand : generation;
        return base == null ? null : base * ratio;
    }

    public static Double grid(Double demand, Double reSupply) {
        if (demand == null) return null;
        return Math.max(demand - (reSupply == null ? 0.0 : reSupply), 0.0);
    }

    public static Double reRate(Double demand, Double reSupply) {
        if (demand == null || reSupply == null || demand <= 0) return null;
        return reSupply / demand * 100.0;
    }
}
