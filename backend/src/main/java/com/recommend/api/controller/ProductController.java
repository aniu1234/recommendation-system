package com.recommend.api.controller;

import com.recommend.api.model.vo.ProductVO;
import com.recommend.api.service.EngineDataService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Product Search REST API
 *
 * Endpoints:
 *   GET /api/products              - List products with pagination
 *   GET /api/products/{id}         - Get product detail
 *   GET /api/products/search       - Search products by keyword
 *   GET /api/products/category/{id}- Get products by category
 */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private static final Logger LOG = LoggerFactory.getLogger(ProductController.class);

    private final EngineDataService engineDataService;

    public ProductController(EngineDataService engineDataService) {
        this.engineDataService = engineDataService;
    }

    /**
     * List products with pagination.
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> listProducts(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String sortBy) {

        List<ProductVO> products = new ArrayList<>(engineDataService.getCatalog());

        if (page < 1 || size < 1 || size > 100 || (categoryId != null && categoryId < 1)) {
            throw new IllegalArgumentException("page/categoryId must be positive and size must be between 1 and 100");
        }
        if (sortBy != null && !Set.of("hot", "price_asc", "price_desc").contains(sortBy)) {
            throw new IllegalArgumentException("sortBy must be hot, price_asc or price_desc");
        }

        // Filter by category
        if (categoryId != null) {
            products = products.stream()
                    .filter(p -> p.getCategoryId() == categoryId)
                    .collect(Collectors.toList());
        }

        // Sort
        if ("hot".equals(sortBy)) {
            products.sort((a, b) -> Double.compare(b.getHotScore(), a.getHotScore()));
        } else if ("price_asc".equals(sortBy)) {
            products.sort(Comparator.comparingDouble(ProductVO::getPrice));
        } else if ("price_desc".equals(sortBy)) {
            products.sort((a, b) -> Double.compare(b.getPrice(), a.getPrice()));
        }

        // Paginate
        int total = products.size();
        long requestedOffset = (long) (page - 1) * size;
        int fromIndex = requestedOffset >= total ? total : (int) requestedOffset;
        int toIndex = Math.min(fromIndex + size, total);
        List<ProductVO> pageData = fromIndex < total
                ? products.subList(fromIndex, toIndex)
                : Collections.emptyList();

        Map<String, Object> response = new HashMap<>();
        response.put("products", pageData);
        response.put("total", total);
        response.put("page", page);
        response.put("size", size);
        response.put("totalPages", (total + size - 1) / size);

        return ResponseEntity.ok(response);
    }

    /**
     * Get product detail by ID.
     */
    @GetMapping("/{id}")
    public ResponseEntity<ProductVO> getProduct(@PathVariable int id) {
        ProductVO product = engineDataService.getProduct(id);
        if (product == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(product);
    }

    /**
     * Search products by keyword.
     */
    @GetMapping("/search")
    public ResponseEntity<Map<String, Object>> searchProducts(
            @RequestParam String keyword,
            @RequestParam(defaultValue = "20") int size) {

        if (keyword == null || keyword.isBlank() || keyword.length() > 100 || size < 1 || size > 100) {
            throw new IllegalArgumentException("keyword is required and size must be between 1 and 100");
        }
        String lowerKeyword = keyword.toLowerCase(Locale.ROOT);
        List<ProductVO> results = engineDataService.getCatalog().stream()
                .filter(p -> p.getProductName().toLowerCase().contains(lowerKeyword)
                        || p.getCategoryName().toLowerCase().contains(lowerKeyword)
                        || (p.getColor() != null && p.getColor().contains(lowerKeyword))
                        || (p.getStyle() != null && p.getStyle().contains(lowerKeyword)))
                .limit(size)
                .collect(Collectors.toList());

        Map<String, Object> response = new HashMap<>();
        response.put("products", results);
        response.put("total", results.size());
        response.put("keyword", keyword);

        return ResponseEntity.ok(response);
    }

    /**
     * Get products by category.
     */
    @GetMapping("/category/{categoryId}")
    public ResponseEntity<Map<String, Object>> getByCategory(
            @PathVariable int categoryId,
            @RequestParam(defaultValue = "20") int size) {

        if (categoryId < 1 || size < 1 || size > 100) {
            throw new IllegalArgumentException("categoryId must be positive and size must be between 1 and 100");
        }
        List<ProductVO> products = engineDataService.getCatalog().stream()
                .filter(p -> p.getCategoryId() == categoryId)
                .sorted((a, b) -> Double.compare(b.getHotScore(), a.getHotScore()))
                .limit(size)
                .collect(Collectors.toList());

        Map<String, Object> response = new HashMap<>();
        response.put("products", products);
        response.put("total", products.size());
        response.put("categoryId", categoryId);
        response.put("categoryName", products.isEmpty() ? "Unknown" : products.get(0).getCategoryName());

        return ResponseEntity.ok(response);
    }

    /**
     * Get all categories.
     */
    @GetMapping("/categories")
    public ResponseEntity<List<Map<String, Object>>> getCategories() {
        Map<Integer, List<ProductVO>> grouped = engineDataService.getCatalog().stream()
                .collect(Collectors.groupingBy(ProductVO::getCategoryId, TreeMap::new, Collectors.toList()));
        return ResponseEntity.ok(grouped.entrySet().stream().map(entry -> {
            Map<String, Object> category = new LinkedHashMap<>();
            category.put("id", entry.getKey());
            category.put("name", entry.getValue().get(0).getCategoryName());
            category.put("productCount", entry.getValue().size());
            return category;
        }).collect(Collectors.toList()));
    }
}
