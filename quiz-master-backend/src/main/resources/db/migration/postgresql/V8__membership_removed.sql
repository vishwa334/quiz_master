-- Piece 4f: a college admin can remove a member (terminal status REMOVED; the row, results and history are kept).
ALTER TABLE membership DROP CONSTRAINT IF EXISTS membership_status_check;
ALTER TABLE membership ADD CONSTRAINT membership_status_check
    CHECK (status IN ('PENDING', 'ACTIVE', 'REJECTED', 'SUSPENDED', 'REMOVED'));
