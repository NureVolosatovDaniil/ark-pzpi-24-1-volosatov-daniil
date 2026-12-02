BEGIN;
DO $$ BEGIN
    IF current_database() NOT IN ('leaktrack_lab3_db', 'leaktrack_lab3_test_db') THEN
        RAISE EXCEPTION 'Use a dedicated LeakTrack database';
    END IF;
END $$;
ALTER TABLE public.device ADD COLUMN device_credential_hash varchar(255) NULL;
ALTER TABLE public.incident ADD COLUMN incident_rejection_reason text NULL;
CREATE TABLE public.detection_evidence (
    evidence_id uuid NOT NULL,
    incident_id uuid NOT NULL,
    reading_id uuid NOT NULL,
    detection_reason text NOT NULL,
    CONSTRAINT detection_evidence_pkey PRIMARY KEY (evidence_id),
    CONSTRAINT uq_evidence_reading UNIQUE (reading_id),
    CONSTRAINT fk_evidence_incident FOREIGN KEY (incident_id) REFERENCES public.incident(incident_id),
    CONSTRAINT fk_evidence_reading FOREIGN KEY (reading_id) REFERENCES public.sensor_reading(reading_id)
);
COMMIT;
