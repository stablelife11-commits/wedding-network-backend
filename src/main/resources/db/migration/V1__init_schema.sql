-- Wedding Network Backend: Initial Production Schema (MySQL 8, InnoDB, utf8mb4)

-- 1. Locations (Shared Place Catalog with canonical deduplication)
CREATE TABLE locations (
    location_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    place_name VARCHAR(150) NOT NULL,
    village_city VARCHAR(120) NOT NULL,
    tehsil VARCHAR(120) NULL,
    district VARCHAR(120) NOT NULL,
    state VARCHAR(100) NOT NULL,
    post_office VARCHAR(120) NULL,
    pincode CHAR(6) NULL,
    latitude DECIMAL(10,8) NULL,
    longitude DECIMAL(11,8) NULL,
    google_place_id VARCHAR(255) NULL,
    canonical_key VARCHAR(400) GENERATED ALWAYS AS (
        CONCAT_WS('|',
            LOWER(TRIM(state)),
            LOWER(TRIM(district)),
            LOWER(TRIM(COALESCE(tehsil, ''))),
            LOWER(TRIM(village_city)),
            COALESCE(pincode, '')
        )
    ) STORED,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_locations_canonical (canonical_key),
    UNIQUE KEY uq_locations_google_place (google_place_id),
    INDEX idx_locations_state_district_village (state, district, village_city),
    INDEX idx_locations_district (district),
    INDEX idx_locations_pincode (pincode),
    INDEX idx_locations_lat_lng (latitude, longitude)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 2. Family Hubs (FK to head_person_id added after persons table creation)
CREATE TABLE family_hubs (
    hub_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    family_name VARCHAR(150) NOT NULL,
    surname VARCHAR(100) NULL,
    native_location_id BIGINT NULL,
    head_person_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at DATETIME(6) NULL,
    INDEX idx_family_hubs_native_loc (native_location_id),
    INDEX idx_family_hubs_head_person (head_person_id),
    INDEX idx_family_hubs_deleted (deleted_at),
    CONSTRAINT fk_family_hubs_native_location FOREIGN KEY (native_location_id) REFERENCES locations (location_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 3. Persons (Genealogy Nodes with Optimistic Locking & Soft Delete)
CREATE TABLE persons (
    person_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(150) NOT NULL,
    gender ENUM('MALE', 'FEMALE', 'OTHER') NULL,
    phone_number VARCHAR(20) NULL,
    whatsapp_opt_in BIT(1) NOT NULL DEFAULT b'1',
    birth_year SMALLINT NULL,
    is_alive BIT(1) NOT NULL DEFAULT b'1',
    father_id BIGINT NULL,
    mother_id BIGINT NULL,
    hub_id BIGINT NULL,
    sibling_group_id BIGINT NULL,
    native_location_id BIGINT NULL,
    current_location_id BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at DATETIME(6) NULL,
    UNIQUE KEY uq_persons_phone (phone_number),
    INDEX idx_persons_father (father_id),
    INDEX idx_persons_mother (mother_id),
    INDEX idx_persons_hub (hub_id),
    INDEX idx_persons_sibling_group (sibling_group_id),
    INDEX idx_persons_native_loc (native_location_id),
    INDEX idx_persons_current_loc (current_location_id),
    INDEX idx_persons_full_name (full_name),
    INDEX idx_persons_deleted (deleted_at),
    FULLTEXT INDEX ft_persons_full_name (full_name),
    CONSTRAINT fk_persons_father FOREIGN KEY (father_id) REFERENCES persons (person_id) ON DELETE SET NULL,
    CONSTRAINT fk_persons_mother FOREIGN KEY (mother_id) REFERENCES persons (person_id) ON DELETE SET NULL,
    CONSTRAINT fk_persons_hub FOREIGN KEY (hub_id) REFERENCES family_hubs (hub_id) ON DELETE SET NULL,
    CONSTRAINT fk_persons_native_location FOREIGN KEY (native_location_id) REFERENCES locations (location_id) ON DELETE SET NULL,
    CONSTRAINT fk_persons_current_location FOREIGN KEY (current_location_id) REFERENCES locations (location_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE family_hubs
    ADD CONSTRAINT fk_family_hubs_head_person FOREIGN KEY (head_person_id) REFERENCES persons (person_id) ON DELETE SET NULL;

-- 4. Person Addresses (Typed Indian Addresses for Lineage, Delivery & Map)
CREATE TABLE person_addresses (
    address_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    address_type ENUM('NATIVE', 'CURRENT', 'IN_LAWS', 'OTHER') NOT NULL,
    street_address VARCHAR(255) NULL,
    is_primary BIT(1) NOT NULL DEFAULT b'1',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    INDEX idx_person_addresses_person_type (person_id, address_type),
    INDEX idx_person_addresses_location (location_id),
    CONSTRAINT fk_person_addresses_person FOREIGN KEY (person_id) REFERENCES persons (person_id) ON DELETE CASCADE,
    CONSTRAINT fk_person_addresses_location FOREIGN KEY (location_id) REFERENCES locations (location_id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 5. User Accounts (Auth Identity decoupled from Genealogy Nodes)
CREATE TABLE user_accounts (
    account_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id BIGINT NOT NULL,
    phone_e164 VARCHAR(20) NOT NULL,
    role ENUM('USER', 'HUB_ADMIN', 'SUPER_ADMIN') NOT NULL DEFAULT 'USER',
    is_verified BIT(1) NOT NULL DEFAULT b'0',
    is_active BIT(1) NOT NULL DEFAULT b'1',
    last_login_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_user_accounts_person (person_id),
    UNIQUE KEY uq_user_accounts_phone (phone_e164),
    CONSTRAINT fk_user_accounts_person FOREIGN KEY (person_id) REFERENCES persons (person_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 6. Refresh Tokens (Persistent Rotating Tokens with Theft Detection)
CREATE TABLE refresh_tokens (
    token_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    account_id BIGINT NOT NULL,
    token_hash VARCHAR(128) NOT NULL,
    family_id VARCHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_refresh_tokens_hash (token_hash),
    INDEX idx_refresh_tokens_family (family_id),
    INDEX idx_refresh_tokens_account (account_id),
    CONSTRAINT fk_refresh_tokens_account FOREIGN KEY (account_id) REFERENCES user_accounts (account_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 7. User Devices (FCM Push Tokens)
CREATE TABLE user_devices (
    device_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    account_id BIGINT NOT NULL,
    fcm_token VARCHAR(255) NOT NULL,
    platform ENUM('ANDROID', 'IOS', 'WEB') NOT NULL DEFAULT 'ANDROID',
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_user_devices_fcm_token (fcm_token),
    INDEX idx_user_devices_account (account_id),
    CONSTRAINT fk_user_devices_account FOREIGN KEY (account_id) REFERENCES user_accounts (account_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 8. Marriages
CREATE TABLE marriages (
    marriage_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    husband_id BIGINT NOT NULL,
    wife_id BIGINT NOT NULL,
    wedding_year SMALLINT NULL,
    wedding_location_id BIGINT NULL,
    in_laws_location_id BIGINT NULL,
    status ENUM('ACTIVE', 'DIVORCED', 'WIDOWED') NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    INDEX idx_marriages_husband (husband_id),
    INDEX idx_marriages_wife (wife_id),
    INDEX idx_marriages_wedding_loc (wedding_location_id),
    INDEX idx_marriages_in_laws_loc (in_laws_location_id),
    CONSTRAINT chk_marriages_distinct_spouses CHECK (husband_id <> wife_id),
    CONSTRAINT fk_marriages_husband FOREIGN KEY (husband_id) REFERENCES persons (person_id) ON DELETE CASCADE,
    CONSTRAINT fk_marriages_wife FOREIGN KEY (wife_id) REFERENCES persons (person_id) ON DELETE CASCADE,
    CONSTRAINT fk_marriages_wedding_location FOREIGN KEY (wedding_location_id) REFERENCES locations (location_id) ON DELETE SET NULL,
    CONSTRAINT fk_marriages_in_laws_location FOREIGN KEY (in_laws_location_id) REFERENCES locations (location_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 9. Events
CREATE TABLE events (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_title VARCHAR(200) NOT NULL,
    event_date DATETIME(6) NOT NULL,
    venue_location_id BIGINT NULL,
    venue_street_address VARCHAR(255) NULL,
    host_person_id BIGINT NULL,
    host_hub_id BIGINT NULL,
    bride_person_id BIGINT NULL,
    groom_person_id BIGINT NULL,
    card_template_url VARCHAR(500) NULL,
    privacy_level ENUM('PUBLIC', 'FAMILY_NETWORK', 'INVITE_ONLY') NOT NULL DEFAULT 'INVITE_ONLY',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    deleted_at DATETIME(6) NULL,
    INDEX idx_events_host_person (host_person_id),
    INDEX idx_events_host_hub (host_hub_id),
    INDEX idx_events_date (event_date),
    INDEX idx_events_deleted (deleted_at),
    CONSTRAINT fk_events_venue_location FOREIGN KEY (venue_location_id) REFERENCES locations (location_id) ON DELETE SET NULL,
    CONSTRAINT fk_events_host_person FOREIGN KEY (host_person_id) REFERENCES persons (person_id) ON DELETE SET NULL,
    CONSTRAINT fk_events_host_hub FOREIGN KEY (host_hub_id) REFERENCES family_hubs (hub_id) ON DELETE SET NULL,
    CONSTRAINT fk_events_bride_person FOREIGN KEY (bride_person_id) REFERENCES persons (person_id) ON DELETE SET NULL,
    CONSTRAINT fk_events_groom_person FOREIGN KEY (groom_person_id) REFERENCES persons (person_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 10. Invitations (Durable Queue & RSVP Tracking)
CREATE TABLE invitations (
    invitation_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id BIGINT NOT NULL,
    person_id BIGINT NOT NULL,
    channel ENUM('WHATSAPP', 'SMS', 'PUSH') NOT NULL DEFAULT 'WHATSAPP',
    personalized_card_url VARCHAR(500) NULL,
    delivery_status ENUM('QUEUED', 'PROCESSING', 'SENT', 'DELIVERED', 'FAILED') NOT NULL DEFAULT 'QUEUED',
    retry_count TINYINT UNSIGNED NOT NULL DEFAULT 0,
    next_retry_at DATETIME(6) NULL,
    provider_message_id VARCHAR(128) NULL,
    rsvp_status ENUM('PENDING', 'COMING', 'NOT_COMING', 'MAYBE') NOT NULL DEFAULT 'PENDING',
    guest_count TINYINT UNSIGNED NOT NULL DEFAULT 1,
    rsvp_token VARCHAR(64) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_invitations_event_person (event_id, person_id),
    UNIQUE KEY uq_invitations_rsvp_token (rsvp_token),
    INDEX idx_invitations_dispatch (event_id, delivery_status, invitation_id),
    INDEX idx_invitations_rsvp (event_id, rsvp_status),
    INDEX idx_invitations_provider_msg (provider_message_id),
    CONSTRAINT fk_invitations_event FOREIGN KEY (event_id) REFERENCES events (event_id) ON DELETE CASCADE,
    CONSTRAINT fk_invitations_person FOREIGN KEY (person_id) REFERENCES persons (person_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 11. India Pincode Master
CREATE TABLE india_pincode_master (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    pincode CHAR(6) NOT NULL,
    post_office VARCHAR(120) NOT NULL,
    tehsil VARCHAR(120) NULL,
    district VARCHAR(120) NOT NULL,
    state VARCHAR(100) NOT NULL,
    latitude DECIMAL(10,8) NULL,
    longitude DECIMAL(11,8) NULL,
    INDEX idx_pincode_master_pin (pincode),
    INDEX idx_pincode_master_state_district (state, district)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

