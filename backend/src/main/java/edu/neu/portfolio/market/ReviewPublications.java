package edu.neu.portfolio.market;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;

/** #4 is optional on the standalone branch. Only invoke its public read API, through the Spring proxy. */
@Component
@Profile("!demo | integration")
@ConditionalOnClass(name = "edu.neu.portfolio.review.PublishedProducts")
class ReviewPublications {
    private final Object source;
    private final Method list;
    private final ObjectMapper mapper;

    ReviewPublications(@Qualifier("publishedProducts") Object source, ObjectMapper mapper)
            throws NoSuchMethodException {
        this.source = source;
        this.list = source.getClass().getMethod("list");
        this.mapper = mapper;
    }

    Map<String, Approval> current() {
        List<Approval> entries = mapper.convertValue(ReflectionUtils.invokeMethod(list, source),
                new TypeReference<List<Approval>>() {});
        return entries.stream().collect(Collectors.toMap(Approval::productId, Function.identity()));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Holding(String code, String name, String category, BigDecimal weight) {
        boolean matches(MarketService.Fund row) {
            return code.equals(row.code()) && name.equals(row.name()) && category.equals(row.category())
                    && weight.compareTo(new BigDecimal(row.weight())) == 0;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Approval(String productId, String code, int version, BigDecimal cashWeight, List<Holding> funds) {
        boolean matches(MarketService.Product product, BigDecimal cash, List<MarketService.Fund> rows) {
            if (!productId.equals(product.id()) || !code.equals(product.code()) || version != product.version()
                    || cashWeight.compareTo(cash) != 0 || funds.size() != rows.size()) return false;
            // Each projected code was already checked for uniqueness. Every approved holding must occur once.
            var byCode = rows.stream().collect(Collectors.toMap(MarketService.Fund::code, Function.identity()));
            for (var holding : funds) {
                var row = byCode.remove(holding.code());
                if (row == null || !holding.matches(row)) return false;
            }
            return byCode.isEmpty();
        }
    }
}
