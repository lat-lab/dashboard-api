package com.companywe.jeonbuktp.dashboard.repository.query;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CEMS DB 조회 (complex, factory, factory_device, factory_device_detail, device_latest, device_history). 읽기만 한다.
 *
 * device_history 는 설비마다 15분에 한 줄씩 쌓이고 usage 가 그 15분의 전력량(kWh)이다.
 * 하루 단위 파티션(기준 crt_dtm)이고 인덱스가 없으므로 crt_dtm 범위를 꼭 함께 건다.
 */
@Repository
@RequiredArgsConstructor
public class CemsQueryRepository {
    private static final DateTimeFormatter PARAM = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter SLOT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 한국 시간으로 받은 시각 문자열을 DB 시각으로 바꾼다 (서버·DB 의 시간대 설정과 상관없이 같은 결과) */
    private static final String KST = "::timestamp AT TIME ZONE 'Asia/Seoul'";
    /**
     * 한 줄이 속하는 15분 구간.
     * 값이 새로 오지 않은 줄은 data_dtm 이 비어 있어 기록 시각(crt_dtm)으로 구간을 잡는다. 기록은 구간이 끝나고 몇 분 뒤에 된다.
     */
    private static final String SLOT_EXPR =
            "date_bin('15 minutes', coalesce(h.data_dtm, h.crt_dtm), timestamptz '2000-01-01 00:00:00+09')";
    /**
     * 구간이 끝난 뒤 늦게 기록되는 줄까지 읽기 위한 여유.
     * 통신이 끊겼다가 복구되어 지난 구간의 값이 한참 뒤에 기록되어도 하루 안이면 합계에 들어간다.
     */
    private static final int LATE_HOURS = 24;

    private final NamedParameterJdbcTemplate jdbc;

    /** 설비 한 대. capacityKw 는 태양광의 설치용량(S02), latestAt 은 새 값을 마지막으로 받은 시각 */
    public record DeviceRow(String deviceUuid, String complexName, String factoryName, Double capacityKw,
                            LocalDateTime latestAt) {
    }

    /** 설비의 15분 구간 전력량 (kWh) */
    public record SlotRow(String deviceUuid, LocalDateTime slot, double kwh) {
    }

    /** 단지 안에서 이름이 맞는 공장들의 설비 (한 가지 설비 유형) */
    public List<DeviceRow> findDevices(String complexName, Collection<String> factoryNames, String deviceType) {
        if (factoryNames.isEmpty()) return List.of();
        return jdbc.query(
                "SELECT d.device_uuid, c.cmpx_nm, f.fctr_nm, " +
                        "       (SELECT CASE WHEN dd.device_item_val ~ '^[0-9]+(\\.[0-9]+)?$' THEN dd.device_item_val::float8 END " +
                        "          FROM factory_device_detail dd WHERE dd.device_uuid = d.device_uuid AND dd.device_item = 'S02') AS capacity_kw, " +
                        "       l.upt_dtm AT TIME ZONE 'Asia/Seoul' AS latest_at " +
                        "  FROM factory_device d " +
                        "  JOIN factory f ON f.fctr_uuid = d.fctr_uuid " +
                        "  JOIN complex c ON c.cmpx_uuid = f.cmpx_uuid " +
                        "  LEFT JOIN device_latest l ON l.device_uuid = d.device_uuid " +
                        " WHERE c.cmpx_nm = :complex AND f.fctr_nm IN (:factories) AND f.del_fg = false " +
                        "   AND d.device_typ_cd = :type " +
                        " ORDER BY f.fctr_nm, d.device_nm, d.device_uuid",
                new MapSqlParameterSource("complex", complexName)
                        .addValue("factories", factoryNames).addValue("type", deviceType),
                (rs, i) -> {
                    Timestamp latest = rs.getTimestamp("latest_at");
                    return new DeviceRow(rs.getString("device_uuid"), rs.getString("cmpx_nm"), rs.getString("fctr_nm"),
                            (Double) rs.getObject("capacity_kw"), latest == null ? null : latest.toLocalDateTime());
                });
    }

    /** 설비별 15분 구간 전력량: from 이상 to 미만의 구간 (한국 시간) */
    public List<SlotRow> findSlots(Collection<String> deviceUuids, Collection<String> deviceTypes,
                                   LocalDateTime from, LocalDateTime to) {
        if (deviceUuids.isEmpty()) return List.of();
        return jdbc.query(
                "SELECT t.device_uuid, to_char(t.slot AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI') AS slot, sum(t.usage) AS kwh " +
                        "  FROM (" + historyInRange() + ") t " +
                        " WHERE t.slot >= (:from)" + KST + " AND t.slot < (:to)" + KST +
                        " GROUP BY t.device_uuid, t.slot",
                rangeParams(deviceUuids, deviceTypes, from, to),
                (rs, i) -> new SlotRow(rs.getString("device_uuid"),
                        LocalDateTime.parse(rs.getString("slot"), SLOT), rs.getDouble("kwh")));
    }

    /** 설비별 전력량 합계 (kWh): from 이상 to 미만의 구간 (한국 시간). 값이 없는 설비는 결과에 없다 */
    public Map<String, Double> sumByDevice(Collection<String> deviceUuids, Collection<String> deviceTypes,
                                           LocalDateTime from, LocalDateTime to) {
        Map<String, Double> result = new HashMap<>();
        if (deviceUuids.isEmpty() || !from.isBefore(to)) return result;
        jdbc.query(
                "SELECT t.device_uuid, sum(t.usage) AS kwh " +
                        "  FROM (" + historyInRange() + ") t " +
                        " WHERE t.slot >= (:from)" + KST + " AND t.slot < (:to)" + KST +
                        " GROUP BY t.device_uuid",
                rangeParams(deviceUuids, deviceTypes, from, to),
                rs -> {
                    result.put(rs.getString("device_uuid"), rs.getDouble("kwh"));
                });
        return result;
    }

    /** 기록 시각으로 파티션을 좁혀 읽은 줄과 그 줄의 15분 구간 */
    private static String historyInRange() {
        return "SELECT h.device_uuid, h.usage, " + SLOT_EXPR + " AS slot " +
                "  FROM device_history h " +
                " WHERE h.crt_dtm >= (:from)" + KST + " AND h.crt_dtm < (:crtTo)" + KST +
                "   AND h.device_typ_cd IN (:types) AND h.device_uuid IN (:ids)";
    }

    private static MapSqlParameterSource rangeParams(Collection<String> deviceUuids, Collection<String> deviceTypes,
                                                     LocalDateTime from, LocalDateTime to) {
        return new MapSqlParameterSource("ids", deviceUuids)
                .addValue("types", deviceTypes)
                .addValue("from", from.format(PARAM))
                .addValue("to", to.format(PARAM))
                .addValue("crtTo", to.plusHours(LATE_HOURS).format(PARAM));
    }
}
