package com.dailyactivity.catalog.application;

import com.dailyactivity.auth.application.AccountService;
import com.dailyactivity.auth.domain.Principal;
import com.dailyactivity.catalog.domain.port.ProductPriceCsvRepository;
import com.dailyactivity.common.ApiException;
import com.dailyactivity.merchant.domain.port.MerchantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ProductPriceCsvService {
    private static final int MAX_PRODUCTS = 500;
    private static final int MAX_PRICE_ROWS = 50_000;
    private static final int MAX_PREVIEW_CHANGES = 1_000;
    private static final int MAX_PREVIEW_ISSUES = 1_000;
    private static final int MAX_AUDIT_CHANGES = 10_000;
    private static final BigDecimal MIN_PRICE = new BigDecimal("0.01");
    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999999999999.99");
    private static final List<String> TIERS = List.of("V1", "V2", "V3", "V4", "V5", "V6");
    private final ProductPriceCsvRepository repository;
    private final AccountService accounts;
    private final MerchantRepository audit;
    private final ObjectMapper mapper;
    private final ProductPriceCsvParser parser = new ProductPriceCsvParser();

    public ProductPriceCsvService(ProductPriceCsvRepository repository, AccountService accounts,
                                  MerchantRepository audit, ObjectMapper mapper) {
        this.repository = repository;
        this.accounts = accounts;
        this.audit = audit;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PriceCsvCount count(Principal principal, FilterRequest request) {
        accounts.requireMenu(principal, "products");
        ProductPriceCsvRepository.Filter filter = filter(request);
        long products = repository.productCount(principal.merchantId(), filter);
        long rows = products * (1L + TIERS.size())
                + repository.quantityPriceCount(principal.merchantId(), filter);
        return new PriceCsvCount(products, rows, MAX_PRODUCTS, MAX_PRICE_ROWS);
    }

    @Transactional(readOnly = true)
    public ExportFile export(Principal principal, FilterRequest request) {
        accounts.requireMenu(principal, "products");
        ProductPriceCsvRepository.Filter filter = filter(request);
        long productCount = repository.productCount(principal.merchantId(), filter);
        long rowCount = productCount * (1L + TIERS.size())
                + repository.quantityPriceCount(principal.merchantId(), filter);
        validateExportSize(productCount, rowCount);
        if (productCount == 0)
            throw ApiException.badRequest("EMPTY_PRICE_EXPORT", "No regular products match the price export filter.");
        List<ProductPriceCsvRepository.ProductPrice> products =
                repository.products(principal.merchantId(), filter, MAX_PRODUCTS + 1);
        if (products.size() > MAX_PRODUCTS)
            throw ApiException.unprocessable("PRICE_CSV_LIMIT_EXCEEDED",
                    "A price export can contain at most 500 products.");
        List<Long> ids = products.stream().map(ProductPriceCsvRepository.ProductPrice::id).toList();
        Map<Long, Map<String, BigDecimal>> fixed = fixedMap(repository.fixedPrices(principal.merchantId(), ids));
        Map<Long, List<ProductPriceCsvRepository.QuantityPrice>> quantities = repository
                .quantityPrices(principal.merchantId(), ids).stream()
                .collect(Collectors.groupingBy(ProductPriceCsvRepository.QuantityPrice::productId));

        StringBuilder csv = new StringBuilder("\ufeff");
        appendLine(csv, ProductPriceCsvParser.HEADERS);
        for (ProductPriceCsvRepository.ProductPrice product : products) {
            appendLine(csv, priceRow(product, "BASE", null, null,
                    product.basePrice(), null, null));
            Map<String, BigDecimal> productFixed = fixed.getOrDefault(product.id(), Map.of());
            for (String tier : TIERS) {
                appendLine(csv, priceRow(product, "FIXED", tier, null,
                        productFixed.get(tier), null, null));
            }
            for (ProductPriceCsvRepository.QuantityPrice quantity : quantities.getOrDefault(product.id(), List.of())) {
                appendLine(csv, priceRow(product, "QUANTITY", quantity.tier(), quantity.minQuantity(),
                        quantity.price(), null, null));
            }
        }
        byte[] content = csv.toString().getBytes(StandardCharsets.UTF_8);
        if (content.length > ProductPriceCsvParser.MAX_FILE_BYTES)
            throw ApiException.unprocessable("PRICE_CSV_LIMIT_EXCEEDED",
                    "The generated price CSV exceeds 5 MiB. Narrow the filters and try again.");
        return new ExportFile(content,
                "product-prices-" + DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC)
                        .format(Instant.now()) + ".csv");
    }

    @Transactional(readOnly = true)
    public PriceCsvPreview preview(Principal principal, MultipartFile file) {
        accounts.requireMenu(principal, "products");
        Upload upload = upload(file);
        List<ProductPriceCsvParser.Row> rows = parser.parse(upload.content());
        return evaluate(principal.merchantId(), rows, false).preview();
    }

    @Transactional
    public PriceCsvImportResult importCsv(Principal principal, MultipartFile file) {
        accounts.requireMenu(principal, "products");
        Upload upload = upload(file);
        List<ProductPriceCsvParser.Row> rows = parser.parse(upload.content());
        Evaluation evaluation = evaluate(principal.merchantId(), rows, true);
        if (!evaluation.issues().isEmpty()) {
            boolean stale = evaluation.issues().stream()
                    .anyMatch(issue -> "PRICE_REVISION_CONFLICT".equals(issue.code()));
            if (stale)
                throw ApiException.conflict("PRICE_CSV_CONFLICT",
                        "Product prices changed after the CSV was exported. Export the current prices again.");
            throw ApiException.unprocessable("INVALID_PRICE_CSV",
                    "The price CSV contains errors. Preview the file and correct the listed rows.");
        }
        int added = count(evaluation.changes(), "ADD");
        int updated = count(evaluation.changes(), "UPDATE");
        int deleted = count(evaluation.changes(), "DELETE");
        if (!evaluation.changes().isEmpty()) {
            apply(principal, evaluation);
            auditImport(principal, upload, evaluation, added, updated, deleted);
        }
        return new PriceCsvImportResult(evaluation.productIds().size(), evaluation.changes().size(),
                added, updated, deleted);
    }

    private Evaluation evaluate(long merchantId, List<ProductPriceCsvParser.Row> rows, boolean lock) {
        List<Issue> issues = new ArrayList<>();
        List<ParsedRow> parsedRows = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (ProductPriceCsvParser.Row row : rows) {
            ParsedRow parsed = parseRow(row, issues);
            if (parsed == null) continue;
            String key = rowKey(parsed);
            if (!keys.add(key)) {
                issues.add(issue(row, parsed.productId(), "productId", "DUPLICATE_PRICE_ROW",
                        "A price point can appear only once in the CSV."));
                continue;
            }
            parsedRows.add(parsed);
        }

        Set<Long> productIds = parsedRows.stream()
                .map(ParsedRow::productId)
                .collect(Collectors.toCollection(TreeSet::new));
        if (productIds.isEmpty()) {
            return new Evaluation(rows.size(), productIds, List.of(), issues, 0,
                    Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of());
        }
        if (productIds.size() > MAX_PRODUCTS)
            throw ApiException.unprocessable("PRICE_CSV_LIMIT_EXCEEDED",
                    "A price CSV can contain at most 500 products.");

        List<Long> idList = List.copyOf(productIds);
        List<ProductPriceCsvRepository.ProductPrice> productRows =
                lock ? repository.lockProducts(merchantId, idList) : repository.productsByIds(merchantId, idList);
        Map<Long, ProductPriceCsvRepository.ProductPrice> products = productRows.stream()
                .collect(Collectors.toMap(ProductPriceCsvRepository.ProductPrice::id, Function.identity()));
        Map<Long, List<ParsedRow>> byProduct = parsedRows.stream()
                .collect(Collectors.groupingBy(ParsedRow::productId, LinkedHashMap::new, Collectors.toList()));

        Set<Long> invalidProducts = new HashSet<>();
        for (Long productId : productIds) {
            List<ParsedRow> rowsForProduct = byProduct.getOrDefault(productId, List.of());
            ParsedRow first = rowsForProduct.isEmpty() ? null : rowsForProduct.get(0);
            ProductPriceCsvRepository.ProductPrice product = products.get(productId);
            if (product == null) {
                issues.add(productIssue(first, productId, "PRODUCT_NOT_FOUND",
                        "The product does not exist in this merchant."));
                invalidProducts.add(productId);
                continue;
            }
            if (!"regular".equals(product.productType())) {
                issues.add(productIssue(first, productId, "PRODUCT_NOT_REGULAR",
                        "Gift products cannot have prices imported."));
                invalidProducts.add(productId);
                continue;
            }
            long revision = rowsForProduct.get(0).priceRevision();
            if (rowsForProduct.stream().anyMatch(row -> row.priceRevision() != revision)) {
                issues.add(productIssue(first, productId, "PRICE_REVISION_MISMATCH",
                        "All rows for the same product must use the same priceRevision."));
                invalidProducts.add(productId);
                continue;
            }
            if (revision != product.priceRevision()) {
                issues.add(productIssue(first, productId, "PRICE_REVISION_CONFLICT",
                        "The product price changed after this CSV was exported."));
                invalidProducts.add(productId);
            }
        }

        Map<Long, BigDecimal> initialBase = new LinkedHashMap<>();
        Map<Long, Map<String, BigDecimal>> initialFixed = new LinkedHashMap<>();
        Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> initialQuantity = new LinkedHashMap<>();
        for (Long productId : productIds) {
            ProductPriceCsvRepository.ProductPrice product = products.get(productId);
            if (product == null) continue;
            initialBase.put(productId, product.basePrice());
            initialFixed.put(productId, new HashMap<>());
            initialQuantity.put(productId, new HashMap<>());
        }
        for (ProductPriceCsvRepository.FixedPrice fixed : repository.fixedPrices(merchantId, idList)) {
            initialFixed.computeIfAbsent(fixed.productId(), ignored -> new HashMap<>())
                    .put(fixed.tier(), fixed.price());
        }
        for (ProductPriceCsvRepository.QuantityPrice quantity : repository.quantityPrices(merchantId, idList)) {
            initialQuantity.computeIfAbsent(quantity.productId(), ignored -> new HashMap<>())
                    .computeIfAbsent(quantity.tier(), ignored -> new TreeMap<>())
                    .put(quantity.minQuantity(), quantity.price());
        }

        Map<Long, BigDecimal> finalBase = new HashMap<>(initialBase);
        Map<Long, Map<String, BigDecimal>> finalFixed = copyFixed(initialFixed);
        Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> finalQuantity = copyQuantity(initialQuantity);
        List<ChangeDraft> drafts = new ArrayList<>();
        Set<Long> changedProducts = new LinkedHashSet<>();
        int unchanged = 0;

        for (Long productId : productIds) {
            if (invalidProducts.contains(productId)) continue;
            ProductPriceCsvRepository.ProductPrice product = products.get(productId);
            for (ParsedRow row : byProduct.getOrDefault(productId, List.of())) {
                boolean changed = applyRow(row, product, finalBase, finalFixed, finalQuantity, drafts, issues);
                if (changed) changedProducts.add(productId);
                else unchanged++;
            }
            validateProductPrices(productId, finalBase.get(productId), finalFixed.get(productId),
                    finalQuantity.get(productId), byProduct.getOrDefault(productId, List.of()).get(0), issues);
        }

        List<PriceCsvChange> changes = drafts.stream().map(draft -> change(draft, finalQuantity)).toList();
        List<Long> changedIds = changedProducts.stream().sorted().toList();
        return new Evaluation(rows.size(), productIds, changes, issues, unchanged,
                initialBase, finalBase, initialFixed, finalFixed, initialQuantity, finalQuantity, changedIds);
    }

    private ParsedRow parseRow(ProductPriceCsvParser.Row row, List<Issue> issues) {
        String version = row.value("formatVersion");
        if (!"1".equals(version)) {
            issues.add(issue(row, null, "formatVersion", "INVALID_FORMAT_VERSION",
                    "formatVersion must be 1."));
            return null;
        }
        Long productId = positiveLong(row.value("productId"));
        if (productId == null) {
            issues.add(issue(row, null, "productId", "INVALID_PRODUCT_ID",
                    "productId must be a positive integer."));
            return null;
        }
        Long revision = nonNegativeLong(row.value("priceRevision"));
        if (revision == null) {
            issues.add(issue(row, productId, "priceRevision", "INVALID_PRICE_REVISION",
                    "priceRevision must be a non-negative integer."));
            return null;
        }
        String priceType = row.value("priceType").toUpperCase(Locale.ROOT);
        if (!List.of("BASE", "FIXED", "QUANTITY").contains(priceType)) {
            issues.add(issue(row, productId, "priceType", "INVALID_PRICE_TYPE",
                    "priceType must be BASE, FIXED or QUANTITY."));
            return null;
        }
        String action = row.value("action").toUpperCase(Locale.ROOT);
        if (!action.isEmpty() && !"DELETE".equals(action)) {
            issues.add(issue(row, productId, "action", "INVALID_ACTION",
                    "action must be blank or DELETE."));
            return null;
        }
        String tier = row.value("tier").toUpperCase(Locale.ROOT);
        if ("BASE".equals(priceType)) {
            if (!tier.isEmpty()) {
                issues.add(issue(row, productId, "tier", "INVALID_TIER",
                        "BASE rows cannot contain a tier."));
                return null;
            }
            tier = null;
        } else if (!TIERS.contains(tier)) {
            issues.add(issue(row, productId, "tier", "INVALID_TIER",
                    "FIXED and QUANTITY rows must use V1 through V6."));
            return null;
        }
        Integer minQuantity = null;
        if ("QUANTITY".equals(priceType)) {
            minQuantity = positiveInt(row.value("minQuantity"));
            if (minQuantity == null) {
                issues.add(issue(row, productId, "minQuantity", "INVALID_MIN_QUANTITY",
                        "QUANTITY rows require a positive minQuantity."));
                return null;
            }
        } else if (!row.value("minQuantity").isEmpty()) {
            issues.add(issue(row, productId, "minQuantity", "INVALID_MIN_QUANTITY",
                    "Only QUANTITY rows can contain minQuantity."));
            return null;
        }
        boolean delete = "DELETE".equals(action);
        String newPriceText = row.value("newPrice");
        BigDecimal newPrice = newPriceText.isEmpty() ? null : price(newPriceText);
        if (newPrice == null && !newPriceText.isEmpty()) {
            issues.add(issue(row, productId, "newPrice", "INVALID_NEW_PRICE",
                    "newPrice must be a positive amount with at most two decimal places."));
            return null;
        }
        if (delete && newPrice != null) {
            issues.add(issue(row, productId, "newPrice", "INVALID_DELETE_ROW",
                    "DELETE rows cannot contain newPrice."));
            return null;
        }
        return new ParsedRow(row.line(), productId, row.value("sku"), revision, priceType, tier,
                minQuantity, newPrice, delete);
    }

    private boolean applyRow(ParsedRow row, ProductPriceCsvRepository.ProductPrice product,
                             Map<Long, BigDecimal> finalBase,
                             Map<Long, Map<String, BigDecimal>> finalFixed,
                             Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> finalQuantity,
                             List<ChangeDraft> drafts, List<Issue> issues) {
        if ("BASE".equals(row.priceType())) {
            if (row.delete()) {
                issues.add(rowIssue(row, "newPrice", "BASE_PRICE_CANNOT_BE_DELETED",
                        "The base price cannot be deleted."));
                return false;
            }
            BigDecimal before = finalBase.get(row.productId());
            if (row.newPrice() == null) return false;
            if (same(before, row.newPrice())) return false;
            finalBase.put(row.productId(), row.newPrice());
            drafts.add(new ChangeDraft(row.productId(), product.sku(), product.name(), "BASE", null, null,
                    before, row.newPrice(), "UPDATE"));
            return true;
        }
        if ("FIXED".equals(row.priceType())) {
            Map<String, BigDecimal> fixed = finalFixed.computeIfAbsent(row.productId(), ignored -> new HashMap<>());
            BigDecimal before = fixed.get(row.tier());
            if (row.delete()) {
                if (before == null) {
                    issues.add(rowIssue(row, "action", "FIXED_PRICE_NOT_FOUND",
                            "No configured fixed price exists for this tier."));
                    return false;
                }
                fixed.remove(row.tier());
                drafts.add(new ChangeDraft(row.productId(), product.sku(), product.name(), "FIXED", row.tier(), null,
                        before, null, "DELETE"));
                return true;
            }
            if (row.newPrice() == null) return false;
            if (same(before, row.newPrice())) return false;
            fixed.put(row.tier(), row.newPrice());
            drafts.add(new ChangeDraft(row.productId(), product.sku(), product.name(), "FIXED", row.tier(), null,
                    before, row.newPrice(), before == null ? "ADD" : "UPDATE"));
            return true;
        }
        TreeMap<Integer, BigDecimal> bands = finalQuantity
                .computeIfAbsent(row.productId(), ignored -> new HashMap<>())
                .computeIfAbsent(row.tier(), ignored -> new TreeMap<>());
        BigDecimal before = bands.get(row.minQuantity());
        if (row.delete()) {
            if (before == null) {
                issues.add(rowIssue(row, "action", "QUANTITY_PRICE_NOT_FOUND",
                        "No quantity price exists for this tier and starting quantity."));
                return false;
            }
            bands.remove(row.minQuantity());
            drafts.add(new ChangeDraft(row.productId(), product.sku(), product.name(), "QUANTITY", row.tier(),
                    row.minQuantity(), before, null, "DELETE"));
            return true;
        }
        if (row.newPrice() == null) {
            if (before == null) {
                issues.add(rowIssue(row, "newPrice", "QUANTITY_PRICE_REQUIRED",
                        "A new quantity price row requires newPrice."));
                return false;
            }
            return false;
        }
        if (same(before, row.newPrice())) return false;
        bands.put(row.minQuantity(), row.newPrice());
        drafts.add(new ChangeDraft(row.productId(), product.sku(), product.name(), "QUANTITY", row.tier(),
                row.minQuantity(), before, row.newPrice(), before == null ? "ADD" : "UPDATE"));
        return true;
    }

    private void validateProductPrices(long productId, BigDecimal base,
                                       Map<String, BigDecimal> fixed,
                                       Map<String, TreeMap<Integer, BigDecimal>> quantity,
                                       ParsedRow first, List<Issue> issues) {
        if (base == null || base.compareTo(MIN_PRICE) < 0)
            issues.add(productIssue(first, productId, "INVALID_BASE_PRICE",
                    "The base price must be at least 0.01."));
        for (Map.Entry<String, BigDecimal> entry : fixed.entrySet()) {
            if (entry.getValue() != null && entry.getValue().compareTo(MIN_PRICE) < 0)
                issues.add(productIssue(first, productId, "INVALID_FIXED_PRICE",
                        "Fixed prices must be at least 0.01."));
        }
        for (Map.Entry<String, TreeMap<Integer, BigDecimal>> tier : quantity.entrySet()) {
            TreeMap<Integer, BigDecimal> bands = tier.getValue();
            if (bands.isEmpty()) continue;
            if (bands.size() > 100)
                issues.add(productIssue(first, productId, "TOO_MANY_QUANTITY_PRICES",
                        "A product level can contain at most 100 quantity prices."));
            if (!bands.containsKey(1))
                issues.add(productIssue(first, productId, "QUANTITY_SCHEDULE_MUST_START_AT_ONE",
                        "Each quantity schedule must start at quantity 1."));
            for (Map.Entry<Integer, BigDecimal> band : bands.entrySet()) {
                if (band.getKey() == null || band.getKey() < 1)
                    issues.add(productIssue(first, productId, "INVALID_MIN_QUANTITY",
                            "Quantity thresholds must be positive."));
                if (band.getValue() == null || band.getValue().compareTo(MIN_PRICE) < 0)
                    issues.add(productIssue(first, productId, "INVALID_QUANTITY_PRICE",
                            "Quantity prices must be at least 0.01."));
            }
        }
    }

    private PriceCsvChange change(ChangeDraft draft,
                                  Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> finalQuantity) {
        Integer maxQuantity = null;
        if ("QUANTITY".equals(draft.priceType()) && draft.afterPrice() != null) {
            Integer next = finalQuantity.getOrDefault(draft.productId(), Map.of())
                    .getOrDefault(draft.tier(), new TreeMap<>())
                    .higherKey(draft.minQuantity());
            maxQuantity = next == null ? null : next - 1;
        }
        return new PriceCsvChange(draft.productId(), draft.sku(), draft.name(), draft.priceType(),
                draft.tier(), draft.minQuantity(), maxQuantity,
                priceText(draft.beforePrice()), priceText(draft.afterPrice()), draft.action());
    }

    private void apply(Principal principal, Evaluation evaluation) {
        long merchantId = principal.merchantId();
        long actorId = principal.userId();
        for (Long productId : evaluation.changedProductIds()) {
            BigDecimal beforeBase = evaluation.initialBase().get(productId);
            BigDecimal afterBase = evaluation.finalBase().get(productId);
            if (!same(beforeBase, afterBase))
                repository.updateBasePrice(merchantId, productId, afterBase, actorId);

            Map<String, BigDecimal> beforeFixed = evaluation.initialFixed().getOrDefault(productId, Map.of());
            Map<String, BigDecimal> afterFixed = evaluation.finalFixed().getOrDefault(productId, Map.of());
            for (String tier : new TreeSet<>(union(beforeFixed.keySet(), afterFixed.keySet()))) {
                BigDecimal before = beforeFixed.get(tier);
                BigDecimal after = afterFixed.get(tier);
                if (before == null) repository.insertFixedPrice(merchantId, productId, tier, after, actorId);
                else if (after == null) repository.deleteFixedPrice(merchantId, productId, tier);
                else if (!same(before, after))
                    repository.updateFixedPrice(merchantId, productId, tier, after, actorId);
            }

            Map<String, TreeMap<Integer, BigDecimal>> beforeQuantity =
                    evaluation.initialQuantity().getOrDefault(productId, Map.of());
            Map<String, TreeMap<Integer, BigDecimal>> afterQuantity =
                    evaluation.finalQuantity().getOrDefault(productId, Map.of());
            for (String tier : new TreeSet<>(union(beforeQuantity.keySet(), afterQuantity.keySet()))) {
                TreeMap<Integer, BigDecimal> beforeBands = beforeQuantity.getOrDefault(tier, new TreeMap<>());
                TreeMap<Integer, BigDecimal> afterBands = afterQuantity.getOrDefault(tier, new TreeMap<>());
                for (Integer min : new TreeSet<>(union(beforeBands.keySet(), afterBands.keySet()))) {
                    BigDecimal before = beforeBands.get(min);
                    BigDecimal after = afterBands.get(min);
                    if (before == null)
                        repository.insertQuantityPrice(merchantId, productId, tier, min, after, actorId);
                    else if (after == null)
                        repository.deleteQuantityPrice(merchantId, productId, tier, min, actorId);
                    else if (!same(before, after))
                        repository.updateQuantityPrice(merchantId, productId, tier, min, after, actorId);
                }
            }
        }
        repository.markPricesChanged(merchantId, evaluation.changedProductIds(), actorId);
    }

    private void auditImport(Principal principal, Upload upload, Evaluation evaluation,
                             int added, int updated, int deleted) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("fileSha256", upload.sha256());
        detail.put("productCount", evaluation.productIds().size());
        detail.put("priceRowCount", evaluation.rowCount());
        detail.put("added", added);
        detail.put("updated", updated);
        detail.put("deleted", deleted);
        detail.put("changeCount", evaluation.changes().size());
        detail.put("changesTruncated", evaluation.changes().size() > MAX_AUDIT_CHANGES);
        detail.put("changes", evaluation.changes().stream().limit(MAX_AUDIT_CHANGES).map(change -> {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("productId", change.productId());
            value.put("sku", change.sku());
            value.put("priceType", change.priceType());
            value.put("tier", change.tier());
            value.put("minQuantity", change.minQuantity());
            value.put("before", change.beforePrice());
            value.put("after", change.afterPrice());
            value.put("action", change.action());
            return value;
        }).toList());
        try {
            audit.audit(principal.merchantId(), principal.actor(), "catalog.importProductPrices",
                    mapper.writeValueAsString(detail));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to audit product price import", e);
        }
    }

    private ProductPriceCsvRepository.Filter filter(FilterRequest request) {
        String type = normalizeProductType(request == null ? null : request.productType());
        Long categoryId = request == null ? null : request.categoryId();
        if (categoryId != null && categoryId < 1)
            throw ApiException.badRequest("INVALID_CATEGORY", "categoryId must be positive.");
        String query = request == null || request.q() == null ? null : request.q().trim();
        return new ProductPriceCsvRepository.Filter(query, categoryId, type,
                request == null ? null : request.active());
    }

    private String normalizeProductType(String value) {
        if (value == null || value.isBlank() || "all".equalsIgnoreCase(value)) return null;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (!List.of("regular", "gift").contains(normalized))
            throw ApiException.badRequest("INVALID_PRODUCT_TYPE_FILTER", "Product type filter is invalid.");
        return normalized;
    }

    private void validateExportSize(long products, long rows) {
        if (products > MAX_PRODUCTS)
            throw ApiException.unprocessable("PRICE_CSV_LIMIT_EXCEEDED",
                    "A price export can contain at most 500 products.");
        if (rows > MAX_PRICE_ROWS)
            throw ApiException.unprocessable("PRICE_CSV_LIMIT_EXCEEDED",
                    "A price export can contain at most 50,000 price rows.");
    }

    private List<Object> priceRow(ProductPriceCsvRepository.ProductPrice product, String priceType,
                                  String tier, Integer minQuantity, BigDecimal currentPrice,
                                  BigDecimal newPrice, String action) {
        return List.of("1", String.valueOf(product.id()), product.sku(), product.name(),
                String.valueOf(product.priceRevision()), priceType, tier == null ? "" : tier,
                minQuantity == null ? "" : String.valueOf(minQuantity), priceText(currentPrice),
                priceText(newPrice), action == null ? "" : action);
    }

    private void appendLine(StringBuilder output, List<?> values) {
        boolean first = true;
        for (Object value : values) {
            if (!first) output.append(',');
            first = false;
            output.append(quote(value));
        }
        output.append("\r\n");
    }

    private String quote(Object value) {
        if (value == null) return "\"\"";
        String text = value.toString();
        if (!text.isEmpty() && ("=+-@".indexOf(text.charAt(0)) >= 0 || text.charAt(0) < 0x20))
            text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private String priceText(BigDecimal value) {
        return value == null ? "" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private Map<Long, Map<String, BigDecimal>> fixedMap(List<ProductPriceCsvRepository.FixedPrice> prices) {
        Map<Long, Map<String, BigDecimal>> result = new HashMap<>();
        for (ProductPriceCsvRepository.FixedPrice price : prices)
            result.computeIfAbsent(price.productId(), ignored -> new HashMap<>()).put(price.tier(), price.price());
        return result;
    }

    private Map<Long, Map<String, BigDecimal>> copyFixed(Map<Long, Map<String, BigDecimal>> source) {
        Map<Long, Map<String, BigDecimal>> result = new HashMap<>();
        source.forEach((productId, prices) -> result.put(productId, new HashMap<>(prices)));
        return result;
    }

    private Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> copyQuantity(
            Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> source) {
        Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> result = new HashMap<>();
        source.forEach((productId, tiers) -> {
            Map<String, TreeMap<Integer, BigDecimal>> copy = new HashMap<>();
            tiers.forEach((tier, bands) -> copy.put(tier, new TreeMap<>(bands)));
            result.put(productId, copy);
        });
        return result;
    }

    private Upload upload(MultipartFile file) {
        if (file == null || file.isEmpty())
            throw ApiException.badRequest("INVALID_PRICE_CSV", "The price CSV file is empty.");
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".csv"))
            throw ApiException.badRequest("INVALID_PRICE_CSV", "Upload a .csv price file.");
        if (file.getSize() > ProductPriceCsvParser.MAX_FILE_BYTES)
            throw ApiException.unprocessable("PRICE_CSV_TOO_LARGE", "The price CSV must not exceed 5 MiB.");
        try {
            byte[] content = file.getBytes();
            return new Upload(content, sha256(content));
        } catch (Exception e) {
            throw ApiException.badRequest("INVALID_PRICE_CSV", "The price CSV could not be read.");
        }
    }

    private String sha256(byte[] content) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to hash price CSV", e);
        }
    }

    private Long positiveLong(String value) {
        try {
            long parsed = Long.parseLong(value);
            return parsed > 0 ? parsed : null;
        } catch (Exception e) {
            return null;
        }
    }

    private Long nonNegativeLong(String value) {
        try {
            long parsed = Long.parseLong(value);
            return parsed >= 0 ? parsed : null;
        } catch (Exception e) {
            return null;
        }
    }

    private Integer positiveInt(String value) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : null;
        } catch (Exception e) {
            return null;
        }
    }

    private BigDecimal price(String value) {
        if (!value.matches("\\d{1,16}(\\.\\d{1,2})?")) return null;
        BigDecimal parsed = new BigDecimal(value).setScale(2, RoundingMode.HALF_UP);
        return parsed.compareTo(MIN_PRICE) >= 0 && parsed.compareTo(MAX_PRICE) <= 0 ? parsed : null;
    }

    private boolean same(BigDecimal left, BigDecimal right) {
        return left != null && right != null && left.compareTo(right) == 0;
    }

    private String rowKey(ParsedRow row) {
        return row.productId() + "|" + row.priceType() + "|"
                + (row.tier() == null ? "" : row.tier()) + "|"
                + (row.minQuantity() == null ? "" : row.minQuantity());
    }

    private int count(List<PriceCsvChange> changes, String action) {
        return (int) changes.stream().filter(change -> action.equals(change.action())).count();
    }

    private Issue issue(ProductPriceCsvParser.Row row, Long productId, String field,
                        String code, String message) {
        return new Issue(row.line(), productId, row.value("sku"), field, code, message);
    }

    private Issue productIssue(ParsedRow row, long productId, String code, String message) {
        return new Issue(row == null ? 0 : row.line(), productId, row == null ? "" : row.sku(),
                "productId", code, message);
    }

    private Issue rowIssue(ParsedRow row, String field, String code, String message) {
        return new Issue(row.line(), row.productId(), row.sku(), field, code, message);
    }

    private <T> Set<T> union(Set<T> left, Set<T> right) {
        Set<T> result = new HashSet<>(left);
        result.addAll(right);
        return result;
    }

    public record FilterRequest(String q, Long categoryId, String productType, Boolean active) {
    }

    public record PriceCsvCount(long productCount, long rowCount, int maxProducts, int maxRows) {
    }

    public record ExportFile(byte[] content, String filename) {
    }

    public record PriceCsvChange(long productId, String sku, String name, String priceType, String tier,
                                 Integer minQuantity, Integer maxQuantity, String beforePrice,
                                 String afterPrice, String action) {
    }

    public record Issue(int line, Long productId, String sku, String field, String code, String message) {
    }

    public record PriceCsvPreview(int productCount, int rowCount, int added, int updated, int deleted,
                                  int unchanged, int changeCount, List<PriceCsvChange> changes,
                                  int issueCount, List<Issue> issues, boolean valid) {
    }

    public record PriceCsvImportResult(int productCount, int changedPrices, int added, int updated,
                                       int deleted) {
    }

    private record ParsedRow(int line, long productId, String sku, long priceRevision, String priceType,
                             String tier, Integer minQuantity, BigDecimal newPrice, boolean delete) {
    }

    private record ChangeDraft(long productId, String sku, String name, String priceType, String tier,
                               Integer minQuantity, BigDecimal beforePrice, BigDecimal afterPrice,
                               String action) {
    }

    private record Upload(byte[] content, String sha256) {
    }

    private record Evaluation(int rowCount, Set<Long> productIds, List<PriceCsvChange> changes,
                              List<Issue> issues, int unchanged,
                              Map<Long, BigDecimal> initialBase, Map<Long, BigDecimal> finalBase,
                              Map<Long, Map<String, BigDecimal>> initialFixed,
                              Map<Long, Map<String, BigDecimal>> finalFixed,
                              Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> initialQuantity,
                              Map<Long, Map<String, TreeMap<Integer, BigDecimal>>> finalQuantity,
                              List<Long> changedProductIds) {
        PriceCsvPreview preview() {
            int added = (int) changes.stream().filter(change -> "ADD".equals(change.action())).count();
            int updated = (int) changes.stream().filter(change -> "UPDATE".equals(change.action())).count();
            int deleted = (int) changes.stream().filter(change -> "DELETE".equals(change.action())).count();
            return new PriceCsvPreview(productIds.size(), rowCount, added, updated, deleted, unchanged,
                    changes.size(), changes.stream().limit(MAX_PREVIEW_CHANGES).toList(),
                    issues.size(), issues.stream().limit(MAX_PREVIEW_ISSUES).toList(), issues.isEmpty());
        }
    }
}
