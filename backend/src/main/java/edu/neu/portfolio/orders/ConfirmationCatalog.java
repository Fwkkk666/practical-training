package edu.neu.portfolio.orders;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 模拟业务确认书的标题与正文。真实电子签署/双录/CA 不在本次实训范围内。
 */
@Component
class ConfirmationCatalog {
    static final String MATCH = "MATCH_CONFIRMATION";
    static final String WARNING = "WARNING_CONFIRMATION";
    static final String SPECIAL_FUND = "SPECIAL_FUND_CONFIRMATION";

    List<ConfirmationDocument> forAssessment(PublishedProduct product, SuitabilityAssessment assessment) {
        if (!assessment.eligible()) {
            return List.of();
        }
        var documents = new ArrayList<ConfirmationDocument>();
        if (assessment.termMatched() && assessment.typesMatched()) {
            documents.add(new ConfirmationDocument(MATCH, "适当性匹配意见及投资者确认书",
                    "经系统检查，该组合产品的风险等级、投资期限和投资品种与您的风险承受能力相匹配。"
                            + "本人已充分了解产品的投资策略、费用安排和投资风险，过往业绩不代表未来表现。"
                            + "本人自愿签约并承担相应投资风险。"));
        } else {
            documents.add(new ConfirmationDocument(WARNING, "不适当警示及投资确认书",
                    "经系统检查，您的风险承受能力等级与该产品风险等级匹配，但投资期限或投资品种存在上述差异。"
                            + "本人已充分了解上述差异、相关限制及由此可能产生的风险，仍自愿申请签约并承担相应投资风险。"));
        }
        if (assessment.requiresSpecialFundConsent()) {
            var funds = assessment.unconsentedRestrictedFunds().stream()
                    .map(fund -> fund.code() + " " + fund.name())
                    .collect(Collectors.joining("、"));
            documents.add(new ConfirmationDocument(SPECIAL_FUND, "封闭/定开基金特别风险提示及事先同意书",
                    "本组合包含以下封闭或定期开放基金：" + funds
                            + "。本人已知悉上述基金的锁定或开放安排、流动性限制及特殊风险，"
                            + "并同意投资上述基金。"));
        }
        return List.copyOf(documents);
    }
}
