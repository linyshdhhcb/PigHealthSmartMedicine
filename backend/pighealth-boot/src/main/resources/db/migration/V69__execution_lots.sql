-- A lot identifies observed packaging for a signed prescription line. No stock delta is inferred.
create table prescription_lot (
    prescription_id uuid not null,
    medicine_revision_id uuid not null,
    lot_no varchar(80) not null check (lot_no=btrim(lot_no) and lot_no<>'' and lot_no !~ '[[:cntrl:]]'),
    action text not null default 'EXECUTE' check (action='EXECUTE'),
    primary key (prescription_id,medicine_revision_id,lot_no),
    foreign key (prescription_id,medicine_revision_id)
        references prescription_line(prescription_id,medicine_revision_id),
    foreign key (prescription_id,action) references prescription_event(prescription_id,action)
);
create index prescription_lot_lookup on prescription_lot(medicine_revision_id,lot_no);
create trigger immutable before update or delete or truncate on prescription_lot
 for each statement execute function reject_audit_edit();
