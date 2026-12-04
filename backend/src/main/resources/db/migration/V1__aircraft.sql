-- All data is synthetic. No real lessor, lessee or aircraft records.
CREATE TABLE aircraft (
    id                         BIGSERIAL PRIMARY KEY,
    msn                        VARCHAR(20)  NOT NULL UNIQUE,
    aircraft_type              VARCHAR(40)  NOT NULL,
    lessee                     VARCHAR(100) NOT NULL,
    scheduled_redelivery_date  DATE         NOT NULL
);

INSERT INTO aircraft (msn, aircraft_type, lessee, scheduled_redelivery_date) VALUES
    ('9001', 'A320-200', 'Atlantic Example Air',  '2027-06-30'),
    ('9002', 'A320-200', 'Northwind Demo Airways', '2027-09-15'),
    ('9003', 'A320-200', 'Atlantic Example Air',  '2028-01-31');
