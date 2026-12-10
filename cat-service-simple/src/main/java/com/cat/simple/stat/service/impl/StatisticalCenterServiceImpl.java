package com.cat.simple.stat.service.impl;

import com.cat.simple.stat.mapper.StatisticalCenterMapper;
import com.cat.simple.stat.model.entity.StatBucket;
import com.cat.simple.stat.model.vo.ChartDataVO;
import com.cat.simple.stat.model.vo.PeopleCountVO;
import com.cat.simple.stat.service.StatisticalCenterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 统计中心业务实现
 */
@Service
@RequiredArgsConstructor
public class StatisticalCenterServiceImpl implements StatisticalCenterService {

    private static final int DEFAULT_DAYS = 7;
    private static final int MAX_DAYS = 90;
    private static final int DEFAULT_TOP_LIMIT = 10;
    private static final int MAX_TOP_LIMIT = 50;

    private final StatisticalCenterMapper statisticalCenterMapper;

    @Override
    public PeopleCountVO peopleCount() {
        long total = statisticalCenterMapper.countActiveUsers();
        LocalDateTime startOfToday = LocalDate.now().atStartOfDay();
        long todayRegister = statisticalCenterMapper.countActiveUsersSince(startOfToday);
        return new PeopleCountVO(total, todayRegister);
    }

    @Override
    public ChartDataVO peopleCreateByDay(int days) {
        int effectiveDays = Math.clamp(days <= 0 ? DEFAULT_DAYS : days, 1, MAX_DAYS);
        LocalDate today = LocalDate.now();
        LocalDate startDate = today.minusDays(effectiveDays - 1L);

        List<StatBucket> buckets = statisticalCenterMapper.registerCountByDate(startDate.atStartOfDay());
        Map<String, Long> countByDay = new HashMap<>();
        if (buckets != null) {
            for (StatBucket bucket : buckets) {
                if (bucket != null && bucket.getLabel() != null) {
                    countByDay.put(bucket.getLabel(), bucket.getCount());
                }
            }
        }

        List<String> xdata = new ArrayList<>(effectiveDays);
        long[] ydata = new long[effectiveDays];
        for (int i = 0; i < effectiveDays; i++) {
            String dayStr = startDate.plusDays(i).format(DateTimeFormatter.ISO_LOCAL_DATE);
            xdata.add(dayStr);
            ydata[i] = countByDay.getOrDefault(dayStr, 0L);
        }
        return new ChartDataVO(xdata, ydata);
    }

    @Override
    public ChartDataVO apiReqTotal(int limit) {
        int effectiveLimit = Math.clamp(limit <= 0 ? DEFAULT_TOP_LIMIT : limit, 1, MAX_TOP_LIMIT);
        List<StatBucket> buckets = statisticalCenterMapper.apiReqTotal(effectiveLimit);
        if (buckets == null || buckets.isEmpty()) {
            return new ChartDataVO(List.of(), new long[0]);
        }

        List<String> xdata = new ArrayList<>(buckets.size());
        long[] ydata = new long[buckets.size()];
        for (int i = 0; i < buckets.size(); i++) {
            StatBucket bucket = buckets.get(i);
            xdata.add(bucket.getLabel());
            ydata[i] = bucket.getCount();
        }
        return new ChartDataVO(xdata, ydata);
    }

}
