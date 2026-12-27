-- Policies now belong to the policy service. Each claim keeps its own copy of the one it was filed against.
alter table claim
    add column policy_number  varchar(20),
    add column policy_address varchar(200),
    add column policy_start   date,
    add column policy_end     date;

update claim
set policy_number = policy.number,
    policy_address = policy.address,
    policy_start = policy.start_date,
    policy_end = policy.end_date
from policy
where policy.id = claim.policy_id;

alter table claim
    alter column policy_number set not null,
    alter column policy_address set not null,
    alter column policy_start set not null,
    alter column policy_end set not null,
    drop column policy_id;

drop table policy;
