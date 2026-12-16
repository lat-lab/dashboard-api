package com.companywe.jeonbuktp.dashboard.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/** application.yml 의 re100 설정: 화면에 넣을 공장 목록과 계산 기준 */
@Getter
@Setter
@ConfigurationProperties(prefix = "re100")
public class Re100Properties {
    /** 수급 밸런스의 RE 공급 비율 (0.42) */
    private double supplyRatio = 0.42;
    /** 비율을 곱하는 기준 */
    private SupplyBasis supplyBasis = SupplyBasis.GENERATION;
    private int cacheSeconds = 30;
    private int monthCacheMinutes = 10;
    private int demandFaultMinutes = 45;
    private int supplyFaultHours = 24;

    private Supply supply = new Supply();
    private Demand demand = new Demand();

    public enum SupplyBasis {
        /** RE 공급 = 발전소 공급(발전 출력) × 비율 */
        GENERATION,
        /** RE 공급 = 산단 집합수요 × 비율 (RE 충당률이 비율로 고정된다) */
        DEMAND
    }

    @Getter
    @Setter
    public static class Supply {
        private String plantName = "A 발전소";
        /** CEMS 설비 유형 코드. S = 태양광 */
        private String deviceType = "S";
        private List<Group> groups = new ArrayList<>();
    }

    @Getter
    @Setter
    public static class Demand {
        private String complex;
        /** CEMS 설비 유형 코드. Z1 = 고압 계측기 */
        private String deviceType = "Z1";
        private List<String> factories = new ArrayList<>();
    }

    /** 한 단지와 그 안의 공장 이름들 (CEMS 의 complex.cmpx_nm, factory.fctr_nm 과 같아야 한다) */
    @Getter
    @Setter
    public static class Group {
        private String complex;
        private List<String> factories = new ArrayList<>();
    }
}
