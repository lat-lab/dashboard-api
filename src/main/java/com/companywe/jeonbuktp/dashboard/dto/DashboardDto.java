package com.companywe.jeonbuktp.dashboard.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 통합관제 화면 한 장에 필요한 값 전부.
 * 전력은 kW(15분 평균), 전력량은 kWh. 값이 없는 항목은 null 로 내려 주고 화면이 "—"로 보여 준다.
 */
@Getter
@Builder
public class DashboardDto {
    /** 업데이트 시각: 값이 들어온 가장 최근 15분 구간. 오늘 값이 아직 없으면 null */
    private LocalDateTime updatedAt;

    private SupplyDto supply;
    private BalanceDto balance;
    /** 금일 수급 추이 (00:00 부터 최근 구간까지 15분 간격) */
    private List<TrendDto> trend;
    private EnergyDto energy;
    private DemandDto demand;

    /** 상태 표시. PARTIAL 은 발전소 전체 상태에만 쓴다(일부 발전소만 장애) */
    public enum Status {
        NORMAL, PARTIAL, FAULT
    }

    /** 공급 · A 발전소 (태양광 발전소들의 합) */
    @Getter
    @Builder
    public static class SupplyDto {
        private String plantName;
        private Status status;
        private int siteCount;
        /** 장애인 발전소 이름 */
        private List<String> faultSites;
        /** 출력률(%) = 현재 출력 ÷ 설비용량 */
        private Double outputRate;
        private Double currentKw;
        private Double capacityKw;
        private Double todayMaxKw;
        private Double todayKwh;
        private Double monthKwh;
        /** ToGridPower (역송). 0 으로 고정 */
        private Double toGridKw;
    }

    /** 실시간 수급 밸런스: 산단 집합수요 = RE 공급 + 한전 수전 */
    @Getter
    @Builder
    public static class BalanceDto {
        private Double demandKw;
        private Double reSupplyKw;
        private Double gridKw;
        private Double reverseKw;
        /** RE 충당률(%) */
        private Double reRate;
        /** RE 공급 비율(%) 과 그 기준 (화면 안내용) */
        private double supplyRatio;
        private String supplyBasis;
    }

    /** 15분 구간 하나 */
    @Getter
    @AllArgsConstructor
    public static class TrendDto {
        /** 구간 시각 "HH:mm" */
        private String time;
        /** 발전량: 발전소 출력 */
        private Double generationKw;
        /** 집합수요 */
        private Double demandKw;
        /** 한전 Net 수전 */
        private Double gridKw;
    }

    /** 에너지량 (kWh) */
    @Getter
    @AllArgsConstructor
    public static class EnergyDto {
        private EnergyRowDto today;
        private EnergyRowDto month;
    }

    @Getter
    @AllArgsConstructor
    public static class EnergyRowDto {
        private Double generationKwh;
        private Double demandKwh;
        /** 한전계통 Net 수전량 */
        private Double netGridKwh;
    }

    /** 수요 · RE100 수용가 */
    @Getter
    @Builder
    public static class DemandDto {
        private String complexName;
        private int siteCount;
        /** 산단 전체 수요 */
        private Double totalKw;
        private List<ConsumerDto> consumers;
    }

    @Getter
    @Builder
    public static class ConsumerDto {
        private String name;
        private Status status;
        private Double currentKw;
        private Double todayKwh;
        private Double monthKwh;
    }
}
