-- Run ONLY against a disposable database after applying V1..V26.
DO $$
#variable_conflict use_variable
DECLARE
  admin_id bigint; tech_id bigint; personal_id bigint; factory_id bigint; hh_id bigint;
  org_id bigint; factory_org bigint; complex_id bigint;
  admin_membership bigint; tech_membership bigint; personal_membership bigint;
  factory_membership bigint; hh_membership bigint; roster_id bigint;
  n bigint; t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['resident_units','resident_enrollments','resident_registration_codes','resident_registration_attempts','direct_resident_applications'] LOOP
    IF to_regclass('public.' || t) IS NOT NULL THEN RAISE EXCEPTION 'Legacy relation exists: %',t; END IF;
  END LOOP;
  FOREACH t IN ARRAY ARRAY['resident_rosters','roster_entries','roster_import_jobs','roster_staging_rows','household_accounts','household_occupancies','household_activation_codes','auth_sessions','verification_challenges','member_phone_contacts','email_find_challenges','member_notifications','notification_event_receipts','visible_member_notifications','visible_member_notifications_personal'] LOOP
    IF to_regclass('public.' || t) IS NULL THEN RAISE EXCEPTION 'Required relation missing: %',t; END IF;
  END LOOP;
  INSERT INTO members(email,password_hash,display_name,email_verified) VALUES ('admin@example.invalid','fixture','Admin',true) RETURNING id INTO admin_id;
  INSERT INTO members(email,password_hash,display_name,email_verified) VALUES ('tech@example.invalid','fixture','Tech',true) RETURNING id INTO tech_id;
  INSERT INTO members(email,password_hash,display_name,email_verified) VALUES ('personal@example.invalid','fixture','Personal',true) RETURNING id INTO personal_id;
  INSERT INTO members(email,password_hash,display_name,email_verified) VALUES ('factory@example.invalid','fixture','Factory',true) RETURNING id INTO factory_id;
  INSERT INTO members(email,password_hash,display_name,account_type,login_id,must_change_password) VALUES (NULL,'fixture','101 / 1001','HOUSEHOLD','hh-test-101',true) RETURNING id INTO hh_id;
  INSERT INTO organizations(applicant_id,name,kind,status) VALUES (admin_id,'Fixture building','BUILDING','ACTIVE') RETURNING id INTO org_id;
  INSERT INTO organizations(applicant_id,name,kind,status) VALUES (factory_id,'Fixture factory','FACTORY','ACTIVE') RETURNING id INTO factory_org;
  INSERT INTO organization_members(organization_id,member_id,role) VALUES (org_id,admin_id,'ADMIN') RETURNING id INTO admin_membership;
  INSERT INTO organization_members(organization_id,member_id,role) VALUES (org_id,tech_id,'TECHNICIAN') RETURNING id INTO tech_membership;
  INSERT INTO organization_members(organization_id,member_id,role) VALUES (org_id,personal_id,'USER') RETURNING id INTO personal_membership;
  INSERT INTO organization_members(organization_id,member_id,role) VALUES (factory_org,factory_id,'USER') RETURNING id INTO factory_membership;
  INSERT INTO organization_members(organization_id,member_id,role) VALUES (org_id,hh_id,'USER') RETURNING id INTO hh_membership;
  INSERT INTO apartment_complexes(display_name,road_address,verification_status) VALUES ('Fixture complex','Fixture address','VERIFIED') RETURNING id INTO complex_id;
  INSERT INTO complex_managements(complex_id,organization_id,status,requested_by,started_at) VALUES (complex_id,org_id,'ACTIVE',admin_id,now());
  INSERT INTO member_complex_access(organization_member_id,complex_id,access_scope,status) VALUES (admin_membership,complex_id,'ADMIN','ACTIVE'),(tech_membership,complex_id,'TECHNICIAN','ACTIVE');
  BEGIN
    INSERT INTO member_complex_access(organization_member_id,complex_id,access_scope,status) VALUES (personal_membership,complex_id,'RESIDENT','ACTIVE');
    RAISE EXCEPTION 'Legacy RESIDENT grant accepted';
  EXCEPTION WHEN check_violation THEN NULL; END;
  BEGIN
    INSERT INTO verification_challenges(id,member_id,purpose,destination_key,code_hash,expires_at) VALUES (gen_random_uuid(),personal_id,'RESIDENT','fixture','fixture',now()+interval '5 minutes');
    RAISE EXCEPTION 'Legacy OTP purpose accepted';
  EXCEPTION WHEN check_violation THEN NULL; END;
  FOREACH t IN ARRAY ARRAY['EMAIL','PASSWORD_RESET','MEMBER_PHONE','MEMBER_PHONE_DEMO'] LOOP
    INSERT INTO verification_challenges(id,member_id,purpose,destination_key,code_hash,expires_at) VALUES (gen_random_uuid(),personal_id,t,'fixture','fixture',now()+interval '5 minutes');
  END LOOP;
  BEGIN
    INSERT INTO organization_members(organization_id,member_id,role) VALUES (factory_org,admin_id,'USER');
    RAISE EXCEPTION 'Second active membership accepted';
  EXCEPTION WHEN unique_violation THEN NULL; END;
  INSERT INTO household_accounts(member_id,organization_id,complex_id,location_id,building_no,unit_no) VALUES (hh_id,org_id,complex_id,101001,'101','1001');
  INSERT INTO resident_rosters(complex_id,organization_id) VALUES (complex_id,org_id) RETURNING id INTO roster_id;
  INSERT INTO roster_entries(roster_id,building_no,unit_no,name,contact_ciphertext,contact_lookup_hmac,status) VALUES (roster_id,'101','1001','Fixture','dummy-cipher','dummy-hmac','ACTIVE');
  UPDATE roster_entries SET status='MOVED_OUT',move_out=current_date WHERE roster_entries.roster_id=roster_id;
  IF NOT EXISTS (SELECT 1 FROM household_accounts WHERE member_id=hh_id AND occupancy_status='VACANT') THEN RAISE EXCEPTION 'Roster changed household state'; END IF;
  BEGIN
    INSERT INTO household_activation_codes(member_id,occupancy_version,code_hash,expires_at,issued_by) VALUES (hh_id,99,'invalid',now()+interval '1 day',admin_id);
    RAISE EXCEPTION 'Activation code accepted without occupancy';
  EXCEPTION WHEN foreign_key_violation THEN NULL; END;
  INSERT INTO household_occupancies(member_id,occupancy_version) VALUES (hh_id,1);
  UPDATE household_accounts SET occupancy_status='ACTIVE',occupancy_version=1 WHERE member_id=hh_id;
  UPDATE members SET must_change_password=false WHERE id=hh_id;
  BEGIN
    INSERT INTO household_occupancies(member_id,occupancy_version) VALUES (hh_id,2);
    RAISE EXCEPTION 'Second open occupancy accepted';
  EXCEPTION WHEN unique_violation THEN NULL; END;
  BEGIN
    INSERT INTO auth_sessions(id,member_id,occupancy_version,expires_at) VALUES (gen_random_uuid(),hh_id,99,now()+interval '1 hour');
    RAISE EXCEPTION 'Session accepted for nonexistent occupancy';
  EXCEPTION WHEN foreign_key_violation THEN NULL; END;
  INSERT INTO auth_sessions(id,member_id,occupancy_version,expires_at) VALUES (gen_random_uuid(),hh_id,1,now()+interval '1 hour');
  INSERT INTO member_notifications(event_id,recipient_membership_id,recipient_role,complex_id,location_id,event_type,resource_id) VALUES
    (gen_random_uuid(),admin_membership,'ADMIN',complex_id,999,'WORK_ORDER_REPORTED',1),
    (gen_random_uuid(),tech_membership,'TECHNICIAN',complex_id,999,'WORK_ORDER_ASSIGNED',2),
    (gen_random_uuid(),personal_membership,'USER',complex_id,999,'WORK_ORDER_REPORTED',3),
    (gen_random_uuid(),factory_membership,'USER',NULL,999,'WORK_ORDER_REPORTED',4);
  SELECT count(*) INTO n FROM visible_member_notifications WHERE recipient_membership_id IN (admin_membership,tech_membership,factory_membership);
  IF n<>3 THEN RAISE EXCEPTION 'Expected 3 authorized personal notifications, found %',n; END IF;
  IF EXISTS (SELECT 1 FROM visible_member_notifications WHERE recipient_membership_id=personal_membership) THEN RAISE EXCEPTION 'Building personal USER sees notification'; END IF;
  INSERT INTO member_notifications(event_id,recipient_membership_id,recipient_role,complex_id,location_id,event_type,resource_id,occupancy_version,recipient_home_location_id) VALUES (gen_random_uuid(),hh_membership,'USER',complex_id,999,'WORK_ORDER_REPORTED',5,1,101001);
  IF NOT EXISTS (SELECT 1 FROM visible_member_notifications WHERE recipient_membership_id=hh_membership AND resource_id=5) THEN RAISE EXCEPTION 'Common-area notification not visible to household'; END IF;
  BEGIN
    INSERT INTO member_notifications(event_id,recipient_membership_id,recipient_role,complex_id,location_id,event_type,resource_id,occupancy_version,recipient_home_location_id) VALUES (gen_random_uuid(),hh_membership,'USER',complex_id,999,'WORK_ORDER_REPORTED',6,1,101002);
    RAISE EXCEPTION 'Wrong home accepted';
  EXCEPTION WHEN check_violation THEN NULL; END;
  BEGIN
    UPDATE member_notifications SET location_id=1000 WHERE recipient_membership_id=hh_membership;
    RAISE EXCEPTION 'Notification identity mutation accepted';
  EXCEPTION WHEN check_violation THEN NULL; END;
  UPDATE household_occupancies SET ended_at=now() WHERE member_id=hh_id AND occupancy_version=1;
  INSERT INTO household_occupancies(member_id,occupancy_version) VALUES (hh_id,2);
  UPDATE household_accounts SET occupancy_version=2 WHERE member_id=hh_id;
  IF EXISTS (SELECT 1 FROM visible_member_notifications WHERE recipient_membership_id=hh_membership) THEN RAISE EXCEPTION 'Prior occupancy notification visible'; END IF;
  BEGIN
    INSERT INTO member_notifications(event_id,recipient_membership_id,recipient_role,complex_id,location_id,event_type,resource_id,occupancy_version,recipient_home_location_id) VALUES (gen_random_uuid(),hh_membership,'USER',complex_id,999,'WORK_ORDER_REPORTED',7,1,101001);
    RAISE EXCEPTION 'Delayed previous occupancy event accepted';
  EXCEPTION WHEN check_violation THEN NULL; END;
  RAISE NOTICE 'PASS: fresh schema and household/notification assertions';
END $$;
