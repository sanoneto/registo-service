CREATE TABLE registos.hours_business_project (
    id uuid PRIMARY KEY,
    company_id uuid NOT NULL,
    name varchar(120) NOT NULL CHECK (btrim(name) <> ''),
    client varchar(120) NOT NULL CHECK (btrim(client) <> ''),
    budget integer NOT NULL CHECK (budget > 0),
    rate numeric(10,2) NOT NULL CHECK (rate >= 0),
    cost numeric(10,2) NOT NULL CHECK (cost >= 0),
    billable boolean NOT NULL,
    UNIQUE(company_id, id), UNIQUE(company_id, name)
);
CREATE TABLE registos.hours_business_entry (
    id uuid PRIMARY KEY,
    company_id uuid NOT NULL,
    project_id uuid NOT NULL,
    author_id uuid NOT NULL,
    work_day date NOT NULL,
    started time NOT NULL,
    finished time NOT NULL CHECK (finished > started),
    FOREIGN KEY (company_id, project_id) REFERENCES registos.hours_business_project(company_id, id),
    UNIQUE (company_id, project_id, author_id, work_day, started, finished)
);
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname='proact_registo_runtime') THEN
        GRANT SELECT, INSERT ON registos.hours_business_project, registos.hours_business_entry TO proact_registo_runtime;
    END IF;
END $$;
