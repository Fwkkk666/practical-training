-- Execute ONLY in a fresh isolated demo database after starting with the demo profile.
-- Do not apply to a shared database. Production migrations never install these fixtures.
INSERT INTO fund_pool (code,name,category,risk_level,index_fund,enabled,authorized,admission_ready,lock_days,opening_arrangement,risk_notice) VALUES
('099998','锁定期验收样例','债券类',2,FALSE,TRUE,TRUE,TRUE,30,'每月首个交易日开放','锁定期间无法赎回，请关注流动性风险'),
('099997','超期验收样例','债券类',2,FALSE,TRUE,TRUE,TRUE,60,'每季开放','存在流动性风险'),
('099996','特殊开放验收样例','债券类',2,FALSE,TRUE,TRUE,TRUE,0,'每季度首个交易日开放','非开放期无法赎回');
INSERT INTO fund_pool (code,name,category) VALUES ('099999','缺资料验收样例','债券类');

INSERT INTO portfolio_allocation_rule VALUES
('STRATEGY','I3_LOCK_REVIEW',1,5,0.01,100,0,100,3,30),
('FEATURE','I3_LOCK_REVIEW',1,5,0.01,100,0,100,3,30);
INSERT INTO portfolio_rule_category VALUES
('STRATEGY','I3_LOCK_REVIEW','债券类'),('FEATURE','I3_LOCK_REVIEW','债券类');

INSERT INTO app_user (id,username,display_name,enabled,password_hash)
SELECT 'a3333333-3333-4333-8333-333333333332','issue3_readonly','只读验收投顾',TRUE,password_hash
FROM app_user WHERE username='advisor1';
INSERT INTO app_user_role VALUES('a3333333-3333-4333-8333-333333333332','ADVISOR');

INSERT INTO portfolio_product(id,code,owner_id,name,risk_level,strategy_code,feature_code,status,version,created_at,updated_at)
SELECT 'a3333333-3333-4333-8333-333333333330','I3LOCKREVIEW',id,'锁定与开放安排验收','R3','I3_LOCK_REVIEW','I3_LOCK_REVIEW','DRAFT',1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)
FROM app_user WHERE username='advisor1';
INSERT INTO portfolio_product(id,code,owner_id,name,risk_level,strategy_code,feature_code,status,version,created_at,updated_at)
VALUES('a3333333-3333-4333-8333-333333333331','I3READONLYREVIEW','a3333333-3333-4333-8333-333333333332','只读状态验收组合','R3','BALANCED','BALANCED','LISTED',1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6));
INSERT INTO portfolio_product_config(product_id,cash_weight,updated_at,concentration_note) VALUES
('a3333333-3333-4333-8333-333333333330',70,UTC_TIMESTAMP(6),''),
('a3333333-3333-4333-8333-333333333331',85,UTC_TIMESTAMP(6),'');
INSERT INTO portfolio_product_config_fund(product_id,fund_code,fund_name,category,weight) VALUES
('a3333333-3333-4333-8333-333333333330','099998','锁定期验收样例','债券类',15),
('a3333333-3333-4333-8333-333333333330','099996','特殊开放验收样例','债券类',15),
('a3333333-3333-4333-8333-333333333331','010201','远山宽基指数','权益类',15);
