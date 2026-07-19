package com.recommend.api.controller;

import com.recommend.api.model.dto.StrategyPolicyUpdateRequest;
import com.recommend.api.model.vo.EngineOverviewVO;
import com.recommend.api.model.vo.ProductVO;
import com.recommend.api.model.vo.StrategyPolicyVO;
import com.recommend.api.service.EngineDataService;
import com.recommend.api.service.EngineOverviewService;
import com.recommend.api.service.StrategyPolicyService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/engine")
public class EngineController {

    @Autowired
    private EngineOverviewService engineOverviewService;

    @Autowired
    private EngineDataService engineDataService;

    @Autowired
    private StrategyPolicyService strategyPolicyService;

    @GetMapping("/overview")
    public ResponseEntity<EngineOverviewVO> overview() {
        return ResponseEntity.ok(engineOverviewService.overview());
    }

    @GetMapping("/products")
    public ResponseEntity<List<ProductVO>> products(@RequestParam(defaultValue = "24") int limit) {
        if (limit < 1 || limit > 200) {
            throw new IllegalArgumentException("limit must be between 1 and 200");
        }
        List<ProductVO> products = engineDataService.getCatalog().stream()
                .sorted(Comparator.comparingDouble(ProductVO::getHotScore).reversed())
                .limit(limit)
                .collect(Collectors.toList());
        return ResponseEntity.ok(products);
    }

    @GetMapping("/policy")
    public ResponseEntity<StrategyPolicyVO> activePolicy() {
        return ResponseEntity.ok(strategyPolicyService.getActivePolicy());
    }

    @GetMapping("/policy/history")
    public ResponseEntity<List<StrategyPolicyVO>> policyHistory() {
        return ResponseEntity.ok(strategyPolicyService.getHistory());
    }

    @PostMapping("/policy/publish")
    public ResponseEntity<StrategyPolicyVO> publishPolicy(@RequestBody StrategyPolicyUpdateRequest request) {
        return ResponseEntity.ok(strategyPolicyService.publish(request));
    }

    @PostMapping("/policy/rollback/{version}")
    public ResponseEntity<StrategyPolicyVO> rollbackPolicy(@PathVariable String version,
                                                            @RequestParam(defaultValue = "console-admin") String operator) {
        return ResponseEntity.ok(strategyPolicyService.rollback(version, operator));
    }
}
