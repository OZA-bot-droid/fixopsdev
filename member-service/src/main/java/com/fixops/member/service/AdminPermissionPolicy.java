package com.fixops.member.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Live authorization; invitation proposals are never effective grants.
 * Mutating callers must hold the organization lock, then relevant complex locks,
 * throughout the protected transaction. No JWT-only or cached grant decisions.
 */
public final class AdminPermissionPolicy {
    private AdminPermissionPolicy() {}

    // Catalog determines the scope. null is organization scope, never a wildcard.
    static final String CHECK = """
        select exists (
          select 1 from organization_members om
          join organizations o on o.id=om.organization_id and o.status='ACTIVE'
          join members m on m.id=om.member_id and m.account_type='PERSONAL'
            and m.email_verified and not m.platform_admin
          join admin_permission_catalog p on p.code=?
          cross join (select cast(? as bigint) as complex_id) requested
          where om.organization_id=? and om.member_id=? and om.role='ADMIN' and om.status='ACTIVE'
            and ((o.kind='FACTORY' and p.factory_allowed and requested.complex_id is null)
              or (o.kind='BUILDING' and p.building_scope='ORG' and requested.complex_id is null)
              or (o.kind='BUILDING' and p.building_scope='COMPLEX' and requested.complex_id is not null
                and exists (select 1 from member_complex_access a
                  join complex_managements cm on cm.organization_id=o.id and cm.complex_id=a.complex_id and cm.status='ACTIVE'
                  join apartment_complexes c on c.id=a.complex_id and c.verification_status='VERIFIED'
                  where a.organization_member_id=om.id and a.complex_id=requested.complex_id
                    and a.access_scope='ADMIN' and a.status='ACTIVE')))
            and (exists (select 1 from organization_admin_owners own
                  where own.organization_id=o.id and own.owner_member_id=om.member_id)
              or exists (select 1 from organization_member_permissions g
                  where g.organization_member_id=om.id and g.permission_code=p.code
                    and g.complex_id is not distinct from requested.complex_id))
        )
        """;

    public static void require(JdbcTemplate db,long org,long actor,Long complex,String... permissions) {
        if(org<=0||actor<=0||(complex!=null&&complex<=0)||permissions==null||permissions.length==0)
            throw denied();
        // Validate every code before making any query. Unknown catalog entries fail closed.
        for(String code:permissions)
            if(code==null||!code.matches("[A-Z][A-Z0-9_]{0,63}"))throw denied();
        for(String code:permissions)
            if(!Boolean.TRUE.equals(db.queryForObject(CHECK,Boolean.class,code,complex,org,actor)))throw denied();
    }

    public static void requireOwner(JdbcTemplate db,long org,long actor) {
        OrganizationAdminPolicy.requireOwner(db,org,actor);
    }

    private static ResponseStatusException denied(){
        return new ResponseStatusException(HttpStatus.FORBIDDEN,"ORG_ACCESS_DENIED");
    }
}
