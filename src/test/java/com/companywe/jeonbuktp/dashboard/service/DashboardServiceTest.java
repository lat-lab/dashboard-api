package com.companywe.jeonbuktp.dashboard.service;

import com.companywe.jeonbuktp.dashboard.config.Re100Properties;
import com.companywe.jeonbuktp.dashboard.config.WebConfig;
import com.companywe.jeonbuktp.dashboard.dto.DashboardDto;
import com.companywe.jeonbuktp.dashboard.dto.DashboardDto.Status;
import com.companywe.jeonbuktp.dashboard.repository.query.CemsQueryRepository;
import com.companywe.jeonbuktp.dashboard.repository.query.CemsQueryRepository.DeviceRow;
import com.companywe.jeonbuktp.dashboard.repository.query.CemsQueryRepository.SlotRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DashboardServiceTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 16, 10, 37);
    private static final LocalDateTime T1000 = LocalDateTime.of(2026, 12, 16, 10, 0);
    private static final LocalDateTime T1015 = LocalDateTime.of(2026, 12, 16, 10, 15);
    private static final LocalDateTime T1030 = LocalDateTime.of(2026, 12, 16, 10, 30);

    private CemsQueryRepository repository;
    private Re100Properties properties;
    private DashboardService service;

    @BeforeEach
    void setUp() {
        repository = mock(CemsQueryRepository.class);
        properties = new Re100Properties();
        Re100Properties.Group seosu = new Re100Properties.Group();
        seosu.setComplex("서수농공단지");
        seosu.setFactories(List.of("SG"));
        Re100Properties.Group seoheung = new Re100Properties.Group();
        seoheung.setComplex("서흥농공단지");
        seoheung.setFactories(List.of("하이스트"));
        properties.getSupply().setGroups(List.of(seosu, seoheung));
        properties.getDemand().setComplex("서수농공단지");
        properties.getDemand().setFactories(List.of("이성당", "SG", "없는공장"));
        service = new DashboardService(repository, properties, Clock.system(WebConfig.ZONE));

        // 태양광: SG 20kW(정상), 하이스트 20kW(한 달 넘게 값 없음)
        when(repository.findDevices("서수농공단지", List.of("SG"), "S"))
                .thenReturn(List.of(new DeviceRow("pv-sg", "서수농공단지", "SG", 20.0, NOW.minusMinutes(3))));
        when(repository.findDevices("서흥농공단지", List.of("하이스트"), "S"))
                .thenReturn(List.of(new DeviceRow("pv-hi", "서흥농공단지", "하이스트", 20.0, NOW.minusDays(40))));
        // 수요: 이성당 계측기 1대, SG 계측기 2대(한 대는 1시간째 값 없음)
        when(repository.findDevices("서수농공단지", List.of("이성당", "SG", "없는공장"), "Z1"))
                .thenReturn(List.of(
                        new DeviceRow("z-lee", "서수농공단지", "이성당", null, NOW.minusMinutes(2)),
                        new DeviceRow("z-sg1", "서수농공단지", "SG", null, NOW.minusMinutes(2)),
                        new DeviceRow("z-sg2", "서수농공단지", "SG", null, NOW.minusMinutes(60))));
        // 15분 전력량(kWh). 10:30 구간은 계측기 3대 중 1대만 먼저 올라온 상태
        when(repository.findSlots(anyCollection(), anyCollection(), any(), any())).thenReturn(List.of(
                new SlotRow("pv-sg", T1000, 1.0), new SlotRow("pv-sg", T1015, 2.5),
                new SlotRow("z-lee", T1000, 40.0), new SlotRow("z-lee", T1015, 50.0), new SlotRow("z-lee", T1030, 55.0),
                new SlotRow("z-sg1", T1000, 10.0), new SlotRow("z-sg1", T1015, 12.5),
                new SlotRow("z-sg2", T1000, 5.0)));
        // 이번 달 어제까지의 합계
        when(repository.sumByDevice(anyCollection(), anyCollection(), any(), any()))
                .thenReturn(Map.of("pv-sg", 300.0, "z-lee", 60000.0, "z-sg1", 20000.0, "z-sg2", 1000.0));
    }

    @Test
    void 현재값은_수요_계측기의_절반_이상이_올라온_가장_최근_구간의_값이다() {
        DashboardDto dashboard = service.build(NOW);

        // 10:30 은 3대 중 1대뿐이라 10:15 를 현재로 본다
        assertEquals(T1015, dashboard.getUpdatedAt());
        // 공급: 2.5 kWh × 4 = 10 kW, 설비용량 40 kW → 출력률 25%
        assertEquals(10.0, dashboard.getSupply().getCurrentKw(), 0.001);
        assertEquals(40.0, dashboard.getSupply().getCapacityKw(), 0.001);
        assertEquals(25.0, dashboard.getSupply().getOutputRate(), 0.001);
        assertEquals(10.0, dashboard.getSupply().getTodayMaxKw(), 0.001);
        assertEquals(3.5, dashboard.getSupply().getTodayKwh(), 0.001);
        assertEquals(303.5, dashboard.getSupply().getMonthKwh(), 0.001);
        assertEquals(0.0, dashboard.getSupply().getToGridKw(), 0.001);
        // 수요: (50 + 12.5) × 4 = 250 kW
        assertEquals(250.0, dashboard.getDemand().getTotalKw(), 0.001);
    }

    @Test
    void 수급_밸런스는_발전소_공급의_42퍼센트를_RE_공급으로_잡는다() {
        DashboardDto.BalanceDto balance = service.build(NOW).getBalance();

        assertEquals(250.0, balance.getDemandKw(), 0.001);
        assertEquals(4.2, balance.getReSupplyKw(), 0.001);   // 10 kW × 42%
        assertEquals(245.8, balance.getGridKw(), 0.001);     // 250 − 4.2
        assertEquals(0.0, balance.getReverseKw(), 0.001);
        assertEquals(1.7, balance.getReRate(), 0.001);       // 4.2 ÷ 250 × 100 = 1.68
    }

    @Test
    void 기준을_집합수요로_바꾸면_충당률이_42퍼센트가_된다() {
        properties.setSupplyBasis(Re100Properties.SupplyBasis.DEMAND);
        DashboardDto.BalanceDto balance = service.build(NOW).getBalance();

        assertEquals(105.0, balance.getReSupplyKw(), 0.001);
        assertEquals(145.0, balance.getGridKw(), 0.001);
        assertEquals(42.0, balance.getReRate(), 0.001);
    }

    @Test
    void 추이는_0시부터_현재_구간까지_15분_간격이다() {
        List<DashboardDto.TrendDto> trend = service.build(NOW).getTrend();

        assertEquals(42, trend.size()); // 00:00 ~ 10:15
        assertEquals("00:00", trend.get(0).getTime());
        assertNull(trend.get(0).getDemandKw());
        DashboardDto.TrendDto last = trend.get(41);
        assertEquals("10:15", last.getTime());
        assertEquals(10.0, last.getGenerationKw(), 0.001);
        assertEquals(250.0, last.getDemandKw(), 0.001);
        assertEquals(245.8, last.getGridKw(), 0.001);
    }

    @Test
    void 에너지량의_Net_수전량도_같은_식으로_계산한다() {
        DashboardDto.EnergyDto energy = service.build(NOW).getEnergy();

        assertEquals(3.5, energy.getToday().getGenerationKwh(), 0.001);
        assertEquals(172.5, energy.getToday().getDemandKwh(), 0.001);       // 145 + 22.5 + 5
        assertEquals(171.03, energy.getToday().getNetGridKwh(), 0.001);     // 172.5 − 3.5 × 42%
        assertEquals(81172.5, energy.getMonth().getDemandKwh(), 0.001);
        assertEquals(81045.03, energy.getMonth().getNetGridKwh(), 0.001);   // 81172.5 − 303.5 × 42%
    }

    @Test
    void 수용가는_설정한_순서대로_나오고_계측기가_하나라도_끊기면_장애다() {
        DashboardDto.DemandDto demand = service.build(NOW).getDemand();

        assertEquals(List.of("이성당", "SG", "없는공장"), demand.getConsumers().stream().map(DashboardDto.ConsumerDto::getName).toList());
        DashboardDto.ConsumerDto lee = demand.getConsumers().get(0);
        assertEquals(Status.NORMAL, lee.getStatus());
        assertEquals(200.0, lee.getCurrentKw(), 0.001);
        assertEquals(145.0, lee.getTodayKwh(), 0.001);
        assertEquals(60145.0, lee.getMonthKwh(), 0.001);
        DashboardDto.ConsumerDto sg = demand.getConsumers().get(1);
        assertEquals(Status.FAULT, sg.getStatus());
        assertEquals(50.0, sg.getCurrentKw(), 0.001);
        assertEquals(21027.5, sg.getMonthKwh(), 0.001);
        // CEMS 에 없는 이름은 값 없이 장애로 보여 준다
        assertEquals(Status.FAULT, demand.getConsumers().get(2).getStatus());
        assertNull(demand.getConsumers().get(2).getCurrentKw());
    }

    @Test
    void 발전소_일부만_값이_끊기면_일부_장애다() {
        DashboardDto.SupplyDto supply = service.build(NOW).getSupply();

        assertEquals(Status.PARTIAL, supply.getStatus());
        assertEquals(2, supply.getSiteCount());
        assertEquals(List.of("하이스트"), supply.getFaultSites());
    }

    @Test
    void 오늘_값이_아직_없으면_현재값은_비우고_누계만_보여_준다() {
        when(repository.findSlots(anyCollection(), anyCollection(), any(), any())).thenReturn(List.of());
        DashboardDto dashboard = service.build(NOW);

        assertNull(dashboard.getUpdatedAt());
        assertNull(dashboard.getSupply().getCurrentKw());
        assertNull(dashboard.getBalance().getDemandKw());
        assertNull(dashboard.getBalance().getReRate());
        assertTrue(dashboard.getTrend().isEmpty());
        assertEquals(300.0, dashboard.getSupply().getMonthKwh(), 0.001);
    }

    @Test
    void 태양광_값이_아직_안_올라온_구간은_현재로_삼지_않는다() {
        // 10:30 구간: 수요 계측기는 모두 올라왔지만 태양광 줄은 아직 기록되지 않은 순간
        when(repository.findSlots(anyCollection(), anyCollection(), any(), any())).thenReturn(List.of(
                new SlotRow("pv-sg", T1015, 2.5),
                new SlotRow("z-lee", T1015, 50.0), new SlotRow("z-sg1", T1015, 12.5),
                new SlotRow("z-lee", T1030, 55.0), new SlotRow("z-sg1", T1030, 15.0), new SlotRow("z-sg2", T1030, 5.0)));
        DashboardDto dashboard = service.build(NOW);

        assertEquals(T1015, dashboard.getUpdatedAt());
        assertEquals(10.0, dashboard.getSupply().getCurrentKw(), 0.001);
        assertEquals(250.0, dashboard.getBalance().getDemandKw(), 0.001);
        assertNotNull(dashboard.getBalance().getReRate());
    }

    @Test
    void 태양광_수집이_멈춰_있으면_수요만으로_현재_구간을_정한다() {
        when(repository.findSlots(anyCollection(), anyCollection(), any(), any())).thenReturn(List.of(
                new SlotRow("z-lee", T1015, 50.0), new SlotRow("z-sg1", T1015, 12.5),
                new SlotRow("z-lee", T1030, 55.0), new SlotRow("z-sg1", T1030, 15.0), new SlotRow("z-sg2", T1030, 5.0)));
        DashboardDto dashboard = service.build(NOW);

        assertEquals(T1030, dashboard.getUpdatedAt());
        assertNull(dashboard.getSupply().getCurrentKw());
        assertEquals(300.0, dashboard.getBalance().getDemandKw(), 0.001);
    }

    @Test
    void 자정_직후에는_어제_마지막_구간을_현재값으로_쓰고_금일_합계에는_넣지_않는다() {
        LocalDateTime midnight = LocalDateTime.of(2026, 12, 16, 0, 2);
        LocalDateTime lastSlot = LocalDateTime.of(2026, 12, 15, 23, 45);
        when(repository.findSlots(anyCollection(), anyCollection(), any(), any())).thenReturn(List.of(
                new SlotRow("pv-sg", lastSlot, 0.0),
                new SlotRow("z-lee", lastSlot, 30.0), new SlotRow("z-sg1", lastSlot, 7.5), new SlotRow("z-sg2", lastSlot, 2.5)));
        DashboardDto dashboard = service.build(midnight);

        assertEquals(lastSlot, dashboard.getUpdatedAt());
        assertEquals(160.0, dashboard.getBalance().getDemandKw(), 0.001);   // (30 + 7.5 + 2.5) × 4
        assertEquals(0.0, dashboard.getSupply().getCurrentKw(), 0.001);
        assertEquals(0.0, dashboard.getEnergy().getToday().getDemandKwh(), 0.001);
        assertEquals(81000.0, dashboard.getEnergy().getMonth().getDemandKwh(), 0.001);
        assertTrue(dashboard.getTrend().isEmpty());
        // 어제 끝부분까지 읽도록 조회 시작을 앞당긴다
        verify(repository).findSlots(anyCollection(), anyCollection(), eq(LocalDateTime.of(2026, 12, 15, 23, 0)), any());
    }

    @Test
    void 화면_값은_정해진_시간_동안_다시_읽지_않는다() {
        service.getDashboard();
        service.getDashboard();

        verify(repository, times(1)).findSlots(anyCollection(), anyCollection(), any(), any());
    }
}
