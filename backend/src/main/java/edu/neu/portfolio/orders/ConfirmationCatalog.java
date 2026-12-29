package edu.neu.portfolio.orders;

import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 模拟业务确认书的标题与正文。真实电子签署/双录/CA 不在本次实训范围内。
 */
@Component
class ConfirmationCatalog {
    static final String MATCH = "MATCH_CONFIRMATION";

    List<ConfirmationDocument> forAssessment(SuitabilityAssessment assessment) {
        if (!assessment.eligible()) {
            return List.of();
        }
        return List.of(new ConfirmationDocument(MATCH, "适当性匹配意见及投资者确认书",
                "经系统检查，该组合产品的风险等级与您的风险承受能力相匹配。"
                        + "本人已充分了解产品的投资策略、费用安排和投资风险，过往业绩不代表未来表现。"
                        + "本人自愿签约并承担相应投资风险。"));
    }
}
