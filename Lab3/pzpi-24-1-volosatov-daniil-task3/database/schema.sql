BEGIN;
DO $$ BEGIN
    IF current_database() NOT IN ('leaktrack_db', 'leaktrack_lab3_db', 'leaktrack_lab3_test_db') THEN
        RAISE EXCEPTION 'Use a dedicated LeakTrack database';
    END IF;
    PERFORM pg_advisory_xact_lock(184631722);
    IF EXISTS (SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
               WHERE n.nspname='public')
       OR EXISTS (SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
                  WHERE n.nspname='public')
       OR EXISTS (SELECT 1 FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace
                  WHERE n.nspname='public') THEN
        RAISE EXCEPTION 'Initialization requires an empty public application schema';
    END IF;
END $$;

-- public.building definition

-- Drop table

-- DROP TABLE public.building;

CREATE TABLE public.building (
	building_id uuid NOT NULL,
	building_name varchar(150) NOT NULL,
	building_address varchar(255) NOT NULL,
	CONSTRAINT building_pkey PRIMARY KEY (building_id)
);


-- public.subscription_plan definition

-- Drop table

-- DROP TABLE public.subscription_plan;

CREATE TABLE public.subscription_plan (
	plan_id uuid NOT NULL,
	plan_name varchar(100) NOT NULL,
	plan_zone_limit int4 NOT NULL,
	plan_features jsonb NULL,
	plan_price numeric(12, 2) NOT NULL,
	CONSTRAINT subscription_plan_pkey PRIMARY KEY (plan_id)
);


-- public."user" definition

-- Drop table

-- DROP TABLE public."user";

CREATE TABLE public."user" (
	user_id uuid NOT NULL,
	user_full_name varchar(200) NOT NULL,
	user_email varchar(255) NOT NULL,
	user_password_hash varchar(255) NOT NULL,
	user_phone varchar(20) NULL,
	user_role varchar(30) NOT NULL,
	user_status varchar(30) NOT NULL,
	user_created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT chk_user_role CHECK (((user_role)::text = ANY ((ARRAY['RESIDENT'::character varying, 'DISPATCHER'::character varying, 'TECHNICIAN'::character varying, 'ADMINISTRATOR'::character varying])::text[]))),
	CONSTRAINT user_pkey PRIMARY KEY (user_id),
	CONSTRAINT user_user_email_key UNIQUE (user_email)
);


-- public.building_subscription definition

-- Drop table

-- DROP TABLE public.building_subscription;

CREATE TABLE public.building_subscription (
	subscription_id uuid NOT NULL,
	subscription_start_date date NOT NULL,
	subscription_end_date date NULL,
	subscription_status varchar(30) NOT NULL,
	building_id uuid NOT NULL,
	plan_id uuid NOT NULL,
	CONSTRAINT building_subscription_pkey PRIMARY KEY (subscription_id),
	CONSTRAINT fk_subscription_building FOREIGN KEY (building_id) REFERENCES public.building(building_id),
	CONSTRAINT fk_subscription_plan FOREIGN KEY (plan_id) REFERENCES public.subscription_plan(plan_id)
);


-- public.user_building_access definition

-- Drop table

-- DROP TABLE public.user_building_access;

CREATE TABLE public.user_building_access (
	access_id uuid NOT NULL,
	user_id uuid NOT NULL,
	building_id uuid NOT NULL,
	CONSTRAINT uq_user_building UNIQUE (user_id, building_id),
	CONSTRAINT user_building_access_pkey PRIMARY KEY (access_id),
	CONSTRAINT fk_access_building FOREIGN KEY (building_id) REFERENCES public.building(building_id),
	CONSTRAINT fk_access_user FOREIGN KEY (user_id) REFERENCES public."user"(user_id)
);


-- public."zone" definition

-- Drop table

-- DROP TABLE public."zone";

CREATE TABLE public."zone" (
	zone_id uuid NOT NULL,
	zone_name varchar(100) NOT NULL,
	zone_description text NULL,
	building_id uuid NOT NULL,
	CONSTRAINT zone_pkey PRIMARY KEY (zone_id),
	CONSTRAINT fk_zone_building FOREIGN KEY (building_id) REFERENCES public.building(building_id)
);


-- public.detection_rule definition

-- Drop table

-- DROP TABLE public.detection_rule;

CREATE TABLE public.detection_rule (
	rule_id uuid NOT NULL,
	rule_parameter varchar(50) NOT NULL,
	rule_operator varchar(20) NOT NULL,
	rule_threshold numeric(12, 3) NOT NULL,
	rule_enabled bool DEFAULT true NOT NULL,
	zone_id uuid NOT NULL,
	CONSTRAINT detection_rule_pkey PRIMARY KEY (rule_id),
	CONSTRAINT fk_rule_zone FOREIGN KEY (zone_id) REFERENCES public."zone"(zone_id)
);


-- public.device definition

-- Drop table

-- DROP TABLE public.device;

CREATE TABLE public.device (
	device_id uuid NOT NULL,
	device_identifier varchar(100) NOT NULL,
	device_status varchar(30) NOT NULL,
	last_seen_at timestamptz NULL,
	device_credential_hash varchar(255) NULL,
	zone_id uuid NOT NULL,
	CONSTRAINT device_device_identifier_key UNIQUE (device_identifier),
	CONSTRAINT device_pkey PRIMARY KEY (device_id),
	CONSTRAINT fk_device_zone FOREIGN KEY (zone_id) REFERENCES public."zone"(zone_id)
);


-- public.incident definition

-- Drop table

-- DROP TABLE public.incident;

CREATE TABLE public.incident (
	incident_id uuid NOT NULL,
	incident_status varchar(30) NOT NULL,
	incident_source varchar(30) NOT NULL,
	incident_rejection_reason text NULL,
	incident_created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	incident_confirmed_at timestamptz NULL,
	incident_closed_at timestamptz NULL,
	zone_id uuid NOT NULL,
	CONSTRAINT incident_pkey PRIMARY KEY (incident_id),
	CONSTRAINT fk_incident_zone FOREIGN KEY (zone_id) REFERENCES public."zone"(zone_id)
);


-- public.incident_status_history definition

-- Drop table

-- DROP TABLE public.incident_status_history;

CREATE TABLE public.incident_status_history (
	history_id uuid NOT NULL,
	history_changed_at timestamptz NOT NULL,
	history_old_status varchar(30) NULL,
	history_new_status varchar(30) NOT NULL,
	user_id uuid NULL,
	incident_id uuid NOT NULL,
	CONSTRAINT incident_status_history_pkey PRIMARY KEY (history_id),
	CONSTRAINT fk_history_incident FOREIGN KEY (incident_id) REFERENCES public.incident(incident_id),
	CONSTRAINT fk_history_user FOREIGN KEY (user_id) REFERENCES public."user"(user_id)
);


-- public.resident_report definition

-- Drop table

-- DROP TABLE public.resident_report;

CREATE TABLE public.resident_report (
	report_id uuid NOT NULL,
	report_description text NOT NULL,
	report_status varchar(30) NOT NULL,
	report_created_at timestamptz DEFAULT CURRENT_TIMESTAMP NOT NULL,
	report_attachments jsonb NULL,
	user_id uuid NOT NULL,
	zone_id uuid NOT NULL,
	incident_id uuid NULL,
	CONSTRAINT resident_report_pkey PRIMARY KEY (report_id),
	CONSTRAINT fk_report_incident FOREIGN KEY (incident_id) REFERENCES public.incident(incident_id),
	CONSTRAINT fk_report_user FOREIGN KEY (user_id) REFERENCES public."user"(user_id),
	CONSTRAINT fk_report_zone FOREIGN KEY (zone_id) REFERENCES public."zone"(zone_id)
);


-- public.sensor_reading definition

-- Drop table

-- DROP TABLE public.sensor_reading;

CREATE TABLE public.sensor_reading (
	reading_id uuid NOT NULL,
	event_identifier varchar(100) NOT NULL,
	measured_at timestamptz NOT NULL,
	leak_signal bool NULL,
	humidity numeric(6, 2) NULL,
	water_level numeric(10, 3) NULL,
	flow_rate numeric(10, 3) NULL,
	device_id uuid NOT NULL,
	CONSTRAINT sensor_reading_pkey PRIMARY KEY (reading_id),
	CONSTRAINT uq_device_event UNIQUE (device_id, event_identifier),
	CONSTRAINT fk_reading_device FOREIGN KEY (device_id) REFERENCES public.device(device_id)
);


-- public.work_order definition

-- Drop table

-- DROP TABLE public.work_order;

CREATE TABLE public.work_order (
	work_order_id uuid NOT NULL,
	work_order_status varchar(30) NOT NULL,
	work_assigned_at timestamptz NOT NULL,
	work_started_at timestamptz NULL,
	work_due_at timestamptz NULL,
	incident_id uuid NOT NULL,
	user_id uuid NOT NULL,
	CONSTRAINT work_order_pkey PRIMARY KEY (work_order_id),
	CONSTRAINT fk_work_order_incident FOREIGN KEY (incident_id) REFERENCES public.incident(incident_id),
	CONSTRAINT fk_work_order_user FOREIGN KEY (user_id) REFERENCES public."user"(user_id)
);


-- public.repair_record definition

-- Drop table

-- DROP TABLE public.repair_record;

CREATE TABLE public.repair_record (
	repair_id uuid NOT NULL,
	repair_description text NOT NULL,
	repair_completed_at timestamptz NOT NULL,
	repair_verification_result varchar(30) NULL,
	repair_verified_by uuid NULL,
	repair_verified_at timestamptz NULL,
	user_id uuid NULL,
	work_order_id uuid NOT NULL,
	CONSTRAINT repair_record_pkey PRIMARY KEY (repair_id),
	CONSTRAINT fk_repair_user FOREIGN KEY (user_id) REFERENCES public."user"(user_id),
	CONSTRAINT fk_repair_work_order FOREIGN KEY (work_order_id) REFERENCES public.work_order(work_order_id)
);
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
