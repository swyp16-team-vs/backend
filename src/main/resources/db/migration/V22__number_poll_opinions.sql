ALTER TABLE poll
    ADD COLUMN last_juror_number BIGINT NOT NULL DEFAULT 0;

ALTER TABLE other_opinion
    ADD COLUMN poll_id BIGINT NULL,
    ADD COLUMN juror_number BIGINT NULL,
    ADD CONSTRAINT uk_other_opinion_poll_juror UNIQUE (poll_id, juror_number),
    ADD CONSTRAINT fk_other_opinion_poll_vote FOREIGN KEY (poll_id, vote_id)
        REFERENCES vote (poll_id, id) ON DELETE CASCADE;
