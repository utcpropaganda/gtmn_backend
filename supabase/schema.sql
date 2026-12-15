begin;
create role gtmn_bot login;
create schema gtmn;
create table gtmn.calendar (
    id integer primary key check (id = 1),
    week_start timestamp without time zone,
    revision bigint not null default 0
);
insert into gtmn.calendar (id) values (1);

create table gtmn.slots (
    room integer not null check (room between 1 and 2),
    slot_index integer not null check (slot_index between 0 and 335),
    kind varchar(10) not null check (kind = 'USER' or kind = 'RECORDING' or kind = 'CLOSED'),
    discord_id bigint,
    primary key (room, slot_index),
    check ((kind = 'USER' and discord_id is not null) or (kind <> 'USER' and discord_id is null))
);

revoke all on schema gtmn from public, anon, authenticated;
revoke all on all tables in schema gtmn from public, anon, authenticated;
grant usage on schema gtmn to gtmn_bot;
grant select, update on gtmn.calendar to gtmn_bot;
grant select, insert, delete on gtmn.slots to gtmn_bot;
commit;
