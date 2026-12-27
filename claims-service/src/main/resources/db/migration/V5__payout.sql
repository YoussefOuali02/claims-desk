-- What the handler approved, and what the policy service then recorded as payable.
alter table claim
    add column approved_amount numeric(12, 2),
    add column excess_applied  numeric(12, 2),
    add column limit_applied   numeric(12, 2),
    add column paid_amount     numeric(12, 2);
