package edu.neu.portfolio.orders;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 组合整体适当性规则：风险等级为强项，投资期限、投资品种为弱项。
 *
 * <p>风险资料无效或风险不匹配直接阻断；期限/品种差异只要求额外的警示确认。
 * 封闭/定开基金还要求期限相容并取得针对相关标的的特别确认；双录/CA 按产品要求阻断。
 * #4 的历史快照缺少适当性字段时返回 null，这里不能把未知当成豁免。</p>
 */
@Component
class SuitabilityEvaluator {

    SuitabilityAssessment assess(PublishedProduct product, CustomerProfile profile) {
        var blocking = new ArrayList<String>();
        var differences = new ArrayList<String>();

        if (!profile.otcEnabled()) {
            blocking.add("OTC 权限未开通，暂不能签约");
        }

        var riskValid = profile.riskProfileValid();
        if (!riskValid) {
            blocking.add("风险测评资料缺失或已失效，请重新测评");
        }
        var riskMatched = riskValid && product.riskLevel() <= profile.riskLevel();
        if (riskValid && !riskMatched) {
            blocking.add("风险等级不匹配：产品 " + product.riskLabel() + " 高于客户 " + profile.riskLabel());
        }

        var termKnown = product.term() != null;
        var termMatched = false;
        if (!termKnown) {
            blocking.add("产品投资期限资料未记录，暂不能签约");
        } else {
            termMatched = product.term().rank() <= profile.acceptableTerm().rank();
            if (!termMatched) {
                differences.add("投资期限不匹配：产品期限（" + product.term().label()
                        + "）超过您可接受的最长期限（" + profile.acceptableTerm().label() + "）");
            }
        }

        var typesKnown = !product.types().isEmpty();
        var typesMatched = false;
        if (!typesKnown) {
            blocking.add("产品投资品种资料未记录，暂不能签约");
        } else {
            var missingTypes = product.types().stream()
                    .filter(type -> !profile.acceptedTypes().contains(type))
                    .toList();
            typesMatched = missingTypes.isEmpty();
            if (!typesMatched) {
                differences.add("投资品种不匹配：您未认可 "
                        + missingTypes.stream().map(ProductType::label).collect(Collectors.joining("、")));
            }
        }

        if (product.dualRecordingRequired() == null || product.caRequired() == null) {
            blocking.add("产品双录或 CA 认证要求资料未记录，暂不能签约");
        } else {
            if (product.dualRecordingRequired() && !profile.recordingCompleted()) {
                blocking.add("产品要素模板要求双录，完成双录后方可签约");
            }
            if (product.caRequired() && !profile.caCompleted()) {
                blocking.add("产品要素模板要求 CA 认证，完成 CA 认证后方可签约");
            }
        }

        var unconsentedFunds = List.<RestrictedFund>of();
        var specialFundConsentRequired = false;
        if (!product.restrictedFunds().isEmpty()) {
            if (termKnown && !termMatched) {
                blocking.add("组合含封闭/定开基金，但您的可接受期限与该产品期限不相容");
            }
            unconsentedFunds = product.restrictedFunds().stream()
                    .filter(fund -> !profile.priorClosedFundConsents().contains(fund.code()))
                    .toList();
            specialFundConsentRequired = !unconsentedFunds.isEmpty();
        }

        var eligible = blocking.isEmpty();
        var result = !eligible ? "BLOCKED" : (termMatched && typesMatched ? "MATCH" : "WARNING");
        return new SuitabilityAssessment(
                profile.otcEnabled(), riskValid, riskMatched, termMatched, typesMatched,
                List.copyOf(differences), List.copyOf(blocking), unconsentedFunds,
                specialFundConsentRequired, result);
    }
}
