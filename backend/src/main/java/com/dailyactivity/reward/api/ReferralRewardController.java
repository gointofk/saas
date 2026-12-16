package com.dailyactivity.reward.api;

import com.dailyactivity.auth.api.AuthSupport;
import com.dailyactivity.auth.api.RequireMenu;
import com.dailyactivity.common.PageResponse;
import com.dailyactivity.reward.application.ReferralRewardService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class ReferralRewardController {
    private final ReferralRewardService service;

    public ReferralRewardController(ReferralRewardService service) {
        this.service = service;
    }

    @GetMapping("/customer/referral-rewards/summary")
    public Map<String, Object> customerSummary(HttpServletRequest request) {
        return service.customerSummary(AuthSupport.principal(request, "customer"));
    }

    @GetMapping("/customer/referral-rewards")
    public PageResponse<Map<String, Object>> customerRecords(@RequestParam(required = false) Integer page,
                                                              HttpServletRequest request) {
        return service.customerRecords(AuthSupport.principal(request, "customer"), page);
    }

    @GetMapping("/customer/credit-ledger")
    public PageResponse<Map<String, Object>> customerLedger(@RequestParam(required = false) Integer page,
                                                             HttpServletRequest request) {
        return service.customerLedger(AuthSupport.principal(request, "customer"), page);
    }

    @RequireMenu("customers")
    @GetMapping("/admin/customers/{customerId}/referral-rewards")
    public Map<String, Object> adminSummary(@PathVariable long customerId, HttpServletRequest request) {
        return service.adminSummary(AuthSupport.principal(request, "seller"), customerId);
    }

    @RequireMenu("customers")
    @GetMapping("/admin/customers/{customerId}/referral-rewards/records")
    public PageResponse<Map<String, Object>> adminRecords(@PathVariable long customerId,
                                                           @RequestParam(required = false) Integer page,
                                                           HttpServletRequest request) {
        return service.adminRecords(AuthSupport.principal(request, "seller"), customerId, page);
    }

    @RequireMenu("customers")
    @GetMapping("/admin/customers/{customerId}/credit-ledger")
    public PageResponse<Map<String, Object>> adminLedger(@PathVariable long customerId,
                                                          @RequestParam(required = false) Integer page,
                                                          HttpServletRequest request) {
        return service.adminLedger(AuthSupport.principal(request, "seller"), customerId, page);
    }

    @RequireMenu("credits")
    @GetMapping("/admin/credits/records")
    public PageResponse<Map<String, Object>> adminCreditRecords(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) Integer page,
            HttpServletRequest request) {
        return service.adminCreditRecords(AuthSupport.principal(request, "seller"), status, q, from, to, page);
    }

    @RequireMenu("credits")
    @GetMapping("/admin/credits/ledger")
    public PageResponse<Map<String, Object>> adminCreditLedger(
            @RequestParam(required = false) String entryType,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) Integer page,
            HttpServletRequest request) {
        return service.adminCreditLedger(AuthSupport.principal(request, "seller"), entryType, q, from, to, page);
    }

    @RequireMenu("credits")
    @PostMapping("/admin/credits/records/{rewardId}/withdraw")
    public Map<String, Object> adminCreditWithdraw(@PathVariable long rewardId, HttpServletRequest request) {
        return service.withdrawReward(AuthSupport.principal(request, "seller"), rewardId);
    }

    @RequireMenu("customers")
    @PostMapping("/admin/customers/{customerId}/referral-rewards/clear")
    public Map<String, Object> adminClear(@PathVariable long customerId,
                                          @RequestBody(required = false) ClearRequest body,
                                          HttpServletRequest request) {
        return service.clearRewards(AuthSupport.principal(request, "seller"), customerId,
                body == null ? null : body.reason());
    }

    public record ClearRequest(String reason) {
    }
}
