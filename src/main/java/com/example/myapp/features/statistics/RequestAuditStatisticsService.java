package com.example.myapp.features.statistics;

import com.example.myapp.features.requestaudit.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class RequestAuditStatisticsService {
    private final AiRequestHistoryRepository historyRepository;
    private final AiRequestErrorRepository errorRepository;

    public Map<String, Object> successStats() {
        LocalDate today = LocalDate.now(); LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        long todayCount = historyRepository.countByCompletedAtBetween(dayStart, now);
        long monthCount = historyRepository.countByCompletedAtBetween(monthStart, now);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalRequestsToday", todayCount);
        result.put("averageRpmToday", rpm(todayCount, dayStart, now));
        result.put("totalRequestsThisMonth", monthCount);
        result.put("averageRpmThisMonth", rpm(monthCount, monthStart, now));
        return result;
    }

    public Map<String, Object> errorStats() {
        LocalDate today = LocalDate.now(); LocalDateTime dayStart = today.atStartOfDay();
        LocalDateTime now = LocalDateTime.now(); LocalDateTime monthStart = today.withDayOfMonth(1).atStartOfDay();
        long todayErrors = errorRepository.countByFailedAtBetween(dayStart, now);
        long monthErrors = errorRepository.countByFailedAtBetween(monthStart, now);
        long todaySuccess = historyRepository.countByCompletedAtBetween(dayStart, now);
        long monthSuccess = historyRepository.countByCompletedAtBetween(monthStart, now);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalErrorsToday", todayErrors); result.put("totalErrorsThisMonth", monthErrors);
        result.put("failureRateToday", rate(todayErrors, todayErrors + todaySuccess));
        result.put("failureRateThisMonth", rate(monthErrors, monthErrors + monthSuccess));
        result.put("dispatchErrorsToday", errorRepository.countByStageAndFailedAtBetween("DISPATCH", dayStart, now));
        result.put("pollErrorsToday", errorRepository.countByStageAndFailedAtBetween("POLL", dayStart, now));
        return result;
    }
    private double rpm(long count, LocalDateTime from, LocalDateTime to) {
        long minutes = Math.max(1, Duration.between(from, to).toMinutes()); return Math.round((count * 100.0 / minutes)) / 100.0;
    }
    private double rate(long errors, long total) { return total == 0 ? 0 : Math.round(errors * 10000.0 / total) / 100.0; }
}
