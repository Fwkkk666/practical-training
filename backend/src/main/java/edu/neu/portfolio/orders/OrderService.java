package edu.neu.portfolio.orders;

import edu.neu.portfolio.identity.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class OrderService {
    private static final String RECEIPT_MESSAGE = "模拟后台已受理本次签约订购申请";

    private final PublishedProductGateway products;
    private final CustomerProfileGateway customers;
    private final SuitabilityEvaluator evaluator;
    private final ConfirmationCatalog confirmations;
    private final SignOrderRepository orders;
    private final TransactionTemplate transactions;

    OrderService(PublishedProductGateway products, CustomerProfileGateway customers,
                 SuitabilityEvaluator evaluator, ConfirmationCatalog confirmations,
                 SignOrderRepository orders, PlatformTransactionManager transactions) {
        this.products = products;
        this.customers = customers;
        this.evaluator = evaluator;
        this.confirmations = confirmations;
        this.orders = orders;
        this.transactions = new TransactionTemplate(transactions);
    }

    List<ProductSummary> availableProducts() {
        return products.listCurrent().stream().map(this::summary).toList();
    }

    @Transactional(readOnly = true)
    SuitabilityCheck check(CurrentUser user, String productId, String versionId) {
        var product = requireCurrentProduct(productId, versionId);
        var profile = requireProfile(user);
        var assessment = evaluator.assess(product, profile);
        var required = confirmations.forAssessment(product, assessment);
        return new SuitabilityCheck(
                product.productId(), product.versionId(), product.name(),
                profile.riskLabel(), product.riskLabel(),
                assessment.otcEnabled(), assessment.riskProfileValid(),
                assessment.riskMatched(), assessment.termMatched(), assessment.typesMatched(),
                assessment.differences(), assessment.blockingReasons(), required,
                assessment.eligible(), assessment.suitabilityResult());
    }

    SignOrderView submit(CurrentUser user, SubmitOrderRequest request) {
        var existing = orders.findByIdempotencyKey(user.id(), request.idempotencyKey());
        if (existing.isPresent()) {
            return replay(existing.get(), request);
        }

        var product = requireCurrentProduct(request.productId(), request.versionId());
        var profile = requireProfile(user);
        var assessment = evaluator.assess(product, profile);
        if (!assessment.eligible()) {
            throw OrderRuleException.conflict("SUITABILITY_BLOCKED",
                    "暂不满足签约条件：" + String.join("；", assessment.blockingReasons()));
        }

        var required = confirmations.forAssessment(product, assessment);
        var confirmed = request.confirmedCodes() == null
                ? Set.<String>of()
                : request.confirmedCodes().stream().filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
        var missing = required.stream().filter(document -> !confirmed.contains(document.code())).toList();
        if (!missing.isEmpty()) {
            throw OrderRuleException.conflict("CONFIRMATION_REQUIRED",
                    "请先阅读并确认：" + missing.stream()
                            .map(ConfirmationDocument::title)
                            .collect(Collectors.joining("、")));
        }

        try {
            return transactions.execute(status -> {
                var replay = orders.findByIdempotencyKey(user.id(), request.idempotencyKey());
                if (replay.isPresent()) {
                    return replay(replay.get(), request);
                }
                if (orders.existsByCustomerProductVersion(user.id(), product.productId(), product.versionId())) {
                    throw OrderRuleException.conflict("DUPLICATE_SIGN_ORDER",
                            "该产品当前版本已提交签约，请勿重复操作");
                }
                var id = UUID.randomUUID().toString();
                var now = Instant.now();
                var stored = new StoredOrder(
                        id, user.id(), product.productId(), product.versionId(), product.name(),
                        profile.riskLabel(), product.riskLabel(),
                        assessment.termMatched(), assessment.typesMatched(), assessment.suitabilityResult(),
                        request.idempotencyKey(),
                        "SIM-" + id.replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT),
                        RECEIPT_MESSAGE, "ACCEPTED", now);
                orders.insert(stored, required);
                return view(stored, required.stream()
                        .map(document -> new ConfirmationAcknowledgement(
                                document.code(), document.title(), stored.createdAt().toString()))
                        .toList());
            });
        } catch (DuplicateKeyException race) {
            var replay = orders.findByIdempotencyKey(user.id(), request.idempotencyKey());
            if (replay.isPresent()) {
                return replay(replay.get(), request);
            }
            throw OrderRuleException.conflict("DUPLICATE_SIGN_ORDER", "该产品当前版本已提交签约，请勿重复操作");
        }
    }

    @Transactional(readOnly = true)
    List<SignOrderView> records(CurrentUser user) {
        return orders.listByCustomer(user.id()).stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    SignOrderView record(CurrentUser user, String id) {
        return orders.findByIdAndCustomer(id, user.id())
                .map(this::toView)
                .orElseThrow(() -> OrderRuleException.notFound("记录不存在"));
    }

    private SignOrderView replay(StoredOrder order, SubmitOrderRequest request) {
        if (!order.productId().equals(request.productId())
                || !order.productVersion().equals(request.versionId())) {
            throw OrderRuleException.conflict("IDEMPOTENCY_KEY_REUSED",
                    "该幂等键已用于其他产品或版本，请重新发起申请");
        }
        return toView(order);
    }

    private SignOrderView toView(StoredOrder order) {
        return view(order, orders.findConfirmations(order.id()));
    }

    private SignOrderView view(StoredOrder order, List<ConfirmationAcknowledgement> confirmations) {
        return new SignOrderView(
                order.id(), order.productId(), order.productVersion(), order.productName(),
                order.status(), order.suitabilityResult(), order.receiptCode(), order.receiptMessage(),
                order.createdAt().toString(), confirmations);
    }

    private PublishedProduct requireCurrentProduct(String productId, String versionId) {
        if (productId == null || productId.isBlank() || versionId == null || versionId.isBlank()) {
            throw OrderRuleException.badRequest("请选择产品及版本");
        }
        return products.findCurrent(productId)
                .filter(product -> product.versionId().equals(versionId))
                .orElseThrow(() -> OrderRuleException.conflict("PRODUCT_VERSION_INVALID",
                        "产品已下架或版本已失效，请返回产品详情重新进入"));
    }

    private CustomerProfile requireProfile(CurrentUser user) {
        return customers.findByUsername(user.username())
                .orElseThrow(() -> OrderRuleException.conflict("CUSTOMER_PROFILE_UNAVAILABLE",
                        "当前客户缺少本地模拟的适当性资料"));
    }

    private ProductSummary summary(PublishedProduct product) {
        return new ProductSummary(
                product.productId(), product.versionId(), product.name(),
                product.riskLabel(), product.term().label(),
                product.types().stream().map(ProductType::label).toList(),
                !product.restrictedFunds().isEmpty(),
                product.requiresRecording(), product.requiresCa());
    }
}
