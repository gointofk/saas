package com.dailyactivity.catalog.api;

import com.dailyactivity.auth.api.AuthSupport;
import com.dailyactivity.auth.api.RequireMenu;
import com.dailyactivity.catalog.application.ProductPriceCsvService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/admin/products/price-csv")
public class ProductPriceCsvController {
    private final ProductPriceCsvService service;

    public ProductPriceCsvController(ProductPriceCsvService service) {
        this.service = service;
    }

    @RequireMenu("products")
    @PostMapping("/count")
    public ProductPriceCsvService.PriceCsvCount count(
            @RequestBody(required = false) ProductPriceCsvService.FilterRequest body,
            HttpServletRequest request) {
        return service.count(AuthSupport.principal(request, "seller"), body);
    }

    @RequireMenu("products")
    @PostMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestBody(required = false) ProductPriceCsvService.FilterRequest body,
            HttpServletRequest request) {
        ProductPriceCsvService.ExportFile file =
                service.export(AuthSupport.principal(request, "seller"), body);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.filename(), StandardCharsets.UTF_8)
                                .build().toString())
                .contentLength(file.content().length)
                .body(file.content());
    }

    @RequireMenu("products")
    @PostMapping("/preview")
    public ProductPriceCsvService.PriceCsvPreview preview(
            @RequestPart("file") MultipartFile file, HttpServletRequest request) {
        return service.preview(AuthSupport.principal(request, "seller"), file);
    }

    @RequireMenu("products")
    @PostMapping("/import")
    public ProductPriceCsvService.PriceCsvImportResult importCsv(
            @RequestPart("file") MultipartFile file, HttpServletRequest request) {
        return service.importCsv(AuthSupport.principal(request, "seller"), file);
    }
}
