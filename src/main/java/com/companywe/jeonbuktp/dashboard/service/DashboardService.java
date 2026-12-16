package com.companywe.jeonbuktp.dashboard.service;

import com.companywe.jeonbuktp.dashboard.config.Re100Properties;
import com.companywe.jeonbuktp.dashboard.dto.DashboardDto;
import com.companywe.jeonbuktp.dashboard.dto.DashboardDto.Status;
import com.companywe.jeonbuktp.dashboard.repository.query.CemsQueryRepository;
import com.companywe.jeonbuktp.dashboard.repository.query.CemsQueryRepository.DeviceRow;
import com.companywe.jeonbuktp.dashboard.repository.query.CemsQueryRepository.SlotRow;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 통합관제 화면 한 장의 값을 모은다.
 * <ul>
 *   <li>공급: 설정한 태양광 발전소들의 합 (A 발전소)</li>
 *   <li>수요: 설정한 수용가들의 고압 계측기 합 (산단 집합수요)</li>
 *   <li>수급 밸런스: {@link BalanceCalculator}</li>
 * </ul>
 * 전력(kW)은 15분 구간 전력량(kWh) × 4 이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {
    static final int SLOT_MINUTES = 15;
    /** 15분 전력량(kWh)을 평균 전력(kW)으로 바꾸는 배수 */
    static final double KW_PER_KWH = 60.0 / SLOT_MINUTES;
    /** 자정 직후 오늘 구간이 아직 없을 때 현재 값으로 쓰려고 어제 끝부분도 함께 읽는다 (분) */
    static final int LOOK_BACK_MINUTES = 60;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final CemsQueryRepository cemsQueryRepository;
    private final Re100Properties properties;
    private final Clock clock;

    private volatile Cached<DashboardDto> dashboardCache;
    private volatile Cached<Map<String, Double>> monthCache;
    /** 이름이 CEMS 와 맞지 않아 경고를 남긴 공장 (같은 경고를 조회할 때마다 되풀이하지 않는다) */
    private final Set<String> warnedSites = ConcurrentHashMap.newKeySet();

    /** 보관해 둔 값. key 가 바뀌면(날이 바뀌면) 시간이 남아도 다시 만든다 */
    private record Cached<T>(T value, LocalDateTime expiresAt, Object key) {
        boolean valid(LocalDateTime now, Object key) {
            return now.isBefore(expiresAt) && java.util.Objects.equals(this.key, key);
        }
    }

    /** 화면 값. 여러 화면이 동시에 열려 있어도 CEMS DB 는 정해진 시간에 한 번만 읽는다 */
    public DashboardDto getDashboard() {
        LocalDateTime now = LocalDateTime.now(clock);
        Cached<DashboardDto> cached = dashboardCache;
        if (cached != null && cached.valid(now, null)) return cached.value();
        synchronized (this) {
            cached = dashboardCache;
            if (cached != null && cached.valid(now, null)) return cached.value();
            DashboardDto dashboard = build(now);
            dashboardCache = new Cached<>(dashboard, now.plusSeconds(properties.getCacheSeconds()), null);
            return dashboard;
        }
    }

    DashboardDto build(LocalDateTime now) {
        Re100Properties.Supply supplyConfig = properties.getSupply();
        Re100Properties.Demand demandConfig = properties.getDemand();

        List<DeviceRow> supplyDevices = new ArrayList<>();
        for (Re100Properties.Group group : supplyConfig.getGroups()) {
            supplyDevices.addAll(cemsQueryRepository.findDevices(group.getComplex(), group.getFactories(), supplyConfig.getDeviceType()));
        }
        List<DeviceRow> demandDevices = cemsQueryRepository.findDevices(
                demandConfig.getComplex(), demandConfig.getFactories(), demandConfig.getDeviceType());

        Set<String> supplyIds = ids(supplyDevices);
        Set<String> demandIds = ids(demandDevices);
        Set<String> allIds = new LinkedHashSet<>(supplyIds);
        allIds.addAll(demandIds);
        Set<String> types = new LinkedHashSet<>(List.of(supplyConfig.getDeviceType(), demandConfig.getDeviceType()));

        LocalDate today = now.toLocalDate();
        LocalDateTime dayStart = today.atStartOfDay();
        List<SlotRow> rows = cemsQueryRepository.findSlots(allIds, types,
                dayStart.minusMinutes(LOOK_BACK_MINUTES), dayStart.plusDays(1));
        Map<String, Double> monthBeforeToday = monthBeforeToday(allIds, types, today, now);

        // 구간별 합계(어제 끝부분 포함)와 오늘의 설비별 합계 (kWh)
        TreeMap<LocalDateTime, Double> supplyBySlot = new TreeMap<>();
        TreeMap<LocalDateTime, Double> demandBySlot = new TreeMap<>();
        Map<LocalDateTime, Integer> demandReported = new HashMap<>();
        Map<String, Double> todayByDevice = new HashMap<>();
        for (SlotRow row : rows) {
            if (row.slot().isAfter(now)) continue;
            if (!row.slot().isBefore(dayStart)) todayByDevice.merge(row.deviceUuid(), row.kwh(), Double::sum);
            if (supplyIds.contains(row.deviceUuid())) {
                supplyBySlot.merge(row.slot(), row.kwh(), Double::sum);
            } else {
                demandBySlot.merge(row.slot(), row.kwh(), Double::sum);
                demandReported.merge(row.slot(), 1, Integer::sum);
            }
        }
        LocalDateTime currentSlot = currentSlot(supplyBySlot, demandBySlot, demandReported, demandIds.size(), !supplyIds.isEmpty());

        // 최근 구간의 설비별 값 (kWh)
        Map<String, Double> currentByDevice = new HashMap<>();
        for (SlotRow row : rows) {
            if (row.slot().equals(currentSlot)) currentByDevice.merge(row.deviceUuid(), row.kwh(), Double::sum);
        }

        Double generationKw = kw(currentSlot == null ? null : supplyBySlot.get(currentSlot));
        Double demandKw = kw(currentSlot == null ? null : demandBySlot.get(currentSlot));
        double todayGeneration = sum(todayByDevice, supplyIds);
        double todayDemand = sum(todayByDevice, demandIds);
        double monthGeneration = sum(monthBeforeToday, supplyIds) + todayGeneration;
        double monthDemand = sum(monthBeforeToday, demandIds) + todayDemand;

        return DashboardDto.builder()
                .updatedAt(currentSlot)
                .supply(supply(supplyDevices, now, generationKw, supplyBySlot.tailMap(dayStart), todayGeneration, monthGeneration))
                .balance(balance(generationKw, demandKw))
                .trend(trend(dayStart, currentSlot, supplyBySlot, demandBySlot))
                .energy(new DashboardDto.EnergyDto(energyRow(todayGeneration, todayDemand), energyRow(monthGeneration, monthDemand)))
                .demand(demand(demandDevices, now, demandKw, currentByDevice, todayByDevice, monthBeforeToday))
                .build();
    }

    /**
     * 화면의 "현재"로 삼는 구간: 수요 계측기의 절반 이상이 값을 올린 가장 최근 구간.
     * (구간이 끝난 직후 일부 설비만 먼저 기록된 순간에 합계가 작게 보이지 않게 한다)
     * CEMS 는 수요 계측기 줄을 태양광 줄보다 수십 초 먼저 기록하므로, 그 구간에 태양광 줄이 아직 없으면
     * 둘 다 갖춘 바로 앞 구간을 쓴다. 앞 구간에도 없으면(태양광 수집이 멈춘 경우) 기다리지 않는다.
     */
    static LocalDateTime currentSlot(TreeMap<LocalDateTime, Double> supplyBySlot, TreeMap<LocalDateTime, Double> demandBySlot,
                                     Map<LocalDateTime, Integer> demandReported, int demandDeviceCount, boolean hasSupply) {
        for (LocalDateTime slot : demandBySlot.descendingKeySet()) {
            if (demandReported.getOrDefault(slot, 0) * 2 < demandDeviceCount) continue;
            if (!hasSupply || supplyBySlot.containsKey(slot)) return slot;
            LocalDateTime previous = slot.minusMinutes(SLOT_MINUTES);
            boolean previousComplete = demandReported.getOrDefault(previous, 0) * 2 >= demandDeviceCount
                    && supplyBySlot.containsKey(previous);
            return previousComplete ? previous : slot;
        }
        if (!demandBySlot.isEmpty()) return demandBySlot.lastKey();
        return supplyBySlot.isEmpty() ? null : supplyBySlot.lastKey();
    }

    private DashboardDto.SupplyDto supply(List<DeviceRow> devices, LocalDateTime now, Double generationKw,
                                          Map<LocalDateTime, Double> todaySupplyBySlot,
                                          double todayKwh, double monthKwh) {
        // 발전소(공장)마다: 설비 중 하나라도 정해진 시간 안에 새 값을 받았으면 정상
        LocalDateTime since = now.minusHours(properties.getSupplyFaultHours());
        Map<String, Boolean> normalBySite = new LinkedHashMap<>();
        for (Re100Properties.Group group : properties.getSupply().getGroups()) {
            for (String factory : group.getFactories()) normalBySite.put(siteKey(group.getComplex(), factory), false);
        }
        double capacity = 0;
        Set<String> foundSites = new LinkedHashSet<>();
        for (DeviceRow device : devices) {
            String site = siteKey(device.complexName(), device.factoryName());
            foundSites.add(site);
            if (device.capacityKw() != null) capacity += device.capacityKw();
            if (isFresh(device, since)) normalBySite.put(site, true);
        }
        normalBySite.keySet().stream().filter(site -> !foundSites.contains(site)).forEach(this::warnMissing);
        List<String> faultSites = normalBySite.entrySet().stream()
                .filter(site -> !site.getValue())
                .map(site -> site.getKey().substring(site.getKey().indexOf('|') + 1))
                .toList();
        Status status = faultSites.isEmpty() ? Status.NORMAL
                : faultSites.size() == normalBySite.size() ? Status.FAULT : Status.PARTIAL;

        Double maxKwh = todaySupplyBySlot.values().stream().max(Double::compare).orElse(null);
        return DashboardDto.SupplyDto.builder()
                .plantName(properties.getSupply().getPlantName())
                .status(status)
                .siteCount(normalBySite.size())
                .faultSites(faultSites)
                .outputRate(generationKw == null || capacity <= 0 ? null : round(generationKw / capacity * 100, 1))
                .currentKw(round(generationKw, 2))
                .capacityKw(capacity <= 0 ? null : round(capacity, 1))
                .todayMaxKw(round(kw(maxKwh), 2))
                .todayKwh(round(todayKwh, 2))
                .monthKwh(round(monthKwh, 2))
                .toGridKw(BalanceCalculator.REVERSE)
                .build();
    }

    private DashboardDto.BalanceDto balance(Double generationKw, Double demandKw) {
        Double reSupplyKw = BalanceCalculator.reSupply(properties.getSupplyBasis(), properties.getSupplyRatio(), generationKw, demandKw);
        return DashboardDto.BalanceDto.builder()
                .demandKw(round(demandKw, 2))
                .reSupplyKw(round(reSupplyKw, 2))
                .gridKw(round(BalanceCalculator.grid(demandKw, reSupplyKw), 2))
                .reverseKw(BalanceCalculator.REVERSE)
                .reRate(round(BalanceCalculator.reRate(demandKw, reSupplyKw), 1))
                .supplyRatio(round(properties.getSupplyRatio() * 100, 1))
                .supplyBasis(properties.getSupplyBasis().name())
                .build();
    }

    /** 00:00 부터 최근 구간까지. 값이 없는 구간은 null 로 두어 그래프가 끊겨 보이게 한다. 오늘 구간이 아직 없으면 비어 있다 */
    private List<DashboardDto.TrendDto> trend(LocalDateTime dayStart, LocalDateTime currentSlot,
                                              TreeMap<LocalDateTime, Double> supplyBySlot, TreeMap<LocalDateTime, Double> demandBySlot) {
        List<DashboardDto.TrendDto> trend = new ArrayList<>();
        if (currentSlot == null) return trend;
        for (LocalDateTime slot = dayStart; !slot.isAfter(currentSlot); slot = slot.plusMinutes(SLOT_MINUTES)) {
            Double generationKw = kw(supplyBySlot.get(slot));
            Double demandKw = kw(demandBySlot.get(slot));
            Double reSupplyKw = BalanceCalculator.reSupply(properties.getSupplyBasis(), properties.getSupplyRatio(), generationKw, demandKw);
            trend.add(new DashboardDto.TrendDto(slot.format(TIME), round(generationKw, 2), round(demandKw, 2),
                    round(BalanceCalculator.grid(demandKw, reSupplyKw), 2)));
        }
        return trend;
    }

    private DashboardDto.EnergyRowDto energyRow(double generationKwh, double demandKwh) {
        Double reSupplyKwh = BalanceCalculator.reSupply(properties.getSupplyBasis(), properties.getSupplyRatio(), generationKwh, demandKwh);
        return new DashboardDto.EnergyRowDto(round(generationKwh, 2), round(demandKwh, 2),
                round(BalanceCalculator.grid(demandKwh, reSupplyKwh), 2));
    }

    private DashboardDto.DemandDto demand(List<DeviceRow> devices, LocalDateTime now, Double totalKw,
                                          Map<String, Double> currentByDevice, Map<String, Double> todayByDevice,
                                          Map<String, Double> monthBeforeToday) {
        LocalDateTime since = now.minusMinutes(properties.getDemandFaultMinutes());
        List<DashboardDto.ConsumerDto> consumers = new ArrayList<>();
        for (String factory : properties.getDemand().getFactories()) {
            List<DeviceRow> meters = devices.stream().filter(device -> device.factoryName().equals(factory)).toList();
            if (meters.isEmpty()) {
                warnMissing(siteKey(properties.getDemand().getComplex(), factory));
                consumers.add(DashboardDto.ConsumerDto.builder().name(factory).status(Status.FAULT).build());
                continue;
            }
            Set<String> meterIds = ids(meters);
            double todayKwh = sum(todayByDevice, meterIds);
            boolean reported = meterIds.stream().anyMatch(currentByDevice::containsKey);
            // 계측기가 여러 대면 모두 새 값을 받고 있어야 정상
            boolean normal = meters.stream().allMatch(meter -> isFresh(meter, since));
            consumers.add(DashboardDto.ConsumerDto.builder()
                    .name(factory)
                    .status(normal ? Status.NORMAL : Status.FAULT)
                    .currentKw(reported ? round(kw(sum(currentByDevice, meterIds)), 2) : null)
                    .todayKwh(round(todayKwh, 2))
                    .monthKwh(round(sum(monthBeforeToday, meterIds) + todayKwh, 2))
                    .build());
        }
        return DashboardDto.DemandDto.builder()
                .complexName(properties.getDemand().getComplex())
                .siteCount(consumers.size())
                .totalKw(round(totalKw, 2))
                .consumers(consumers)
                .build();
    }

    /** 이번 달 1일부터 어제까지의 설비별 합계 (kWh). 한 달치를 읽으므로 자주 다시 계산하지 않는다 */
    private Map<String, Double> monthBeforeToday(Set<String> deviceUuids, Set<String> types, LocalDate today, LocalDateTime now) {
        Cached<Map<String, Double>> cached = monthCache;
        if (cached != null && cached.valid(now, today)) return cached.value();
        Map<String, Double> sums = cemsQueryRepository.sumByDevice(deviceUuids, types,
                today.withDayOfMonth(1).atStartOfDay(), today.atStartOfDay());
        monthCache = new Cached<>(sums, now.plusMinutes(properties.getMonthCacheMinutes()), today);
        return sums;
    }

    /** 설정한 공장 이름으로 CEMS 에서 설비를 찾지 못했을 때. 화면에는 장애로 나온다 */
    private void warnMissing(String site) {
        if (warnedSites.add(site)) {
            log.warn("[dashboard] CEMS 에서 '{}' 의 설비를 찾지 못했습니다. application.yml 의 단지·공장 이름을 확인하세요.", site.replace('|', ' '));
        }
    }

    private static boolean isFresh(DeviceRow device, LocalDateTime since) {
        return device.latestAt() != null && !device.latestAt().isBefore(since);
    }

    private static Set<String> ids(List<DeviceRow> devices) {
        Set<String> ids = new LinkedHashSet<>();
        devices.forEach(device -> ids.add(device.deviceUuid()));
        return ids;
    }

    private static String siteKey(String complex, String factory) {
        return complex + "|" + factory;
    }

    private static double sum(Map<String, Double> byDevice, Set<String> deviceUuids) {
        double sum = 0;
        for (String id : deviceUuids) sum += byDevice.getOrDefault(id, 0.0);
        return sum;
    }

    private static Double kw(Double kwh) {
        return kwh == null ? null : kwh * KW_PER_KWH;
    }

    private static Double round(Double value, int digits) {
        if (value == null) return null;
        double scale = Math.pow(10, digits);
        return Math.round(value * scale) / scale;
    }
}
