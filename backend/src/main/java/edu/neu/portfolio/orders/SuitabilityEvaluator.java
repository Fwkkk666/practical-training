package edu.neu.portfolio.orders;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 客户适当性规则：#6 当前验收范围按组合整体检查 OTC 权限和风险等级匹配。
 *
 * <p>风险等级为强项，必须匹配；OTC 未开通或风险资料无效时阻断。
 * 投资期限、投资品种、封闭基金事先同意、双录/CA 等扩展属性 #4 暂未提供结构化字段，
 * 不在当前 #6 的接口契约内。</p>
 */
@Component
class SuitabilityEvaluator {

    SuitabilityAssessment assess(PublishedProduct product, CustomerProfile profile) {
        var blocking = new ArrayList<String>();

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
        var eligible = blocking.isEmpty();
        return new SuitabilityAssessment(profile.otcEnabled(), riskValid, riskMatched,
                List.copyOf(blocking), eligible ? "MATCH" : "BLOCKED");
    }
}
