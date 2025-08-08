package com.example.workflow.config;


import org.cibseven.bpm.engine.identity.Group;
import org.cibseven.bpm.engine.identity.User;
import org.cibseven.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.cibseven.bpm.engine.impl.identity.WritableIdentityProvider;
import org.cibseven.bpm.engine.impl.identity.db.DbGroupQueryImpl;
import org.cibseven.bpm.engine.impl.identity.db.DbIdentityServiceProvider;
import org.cibseven.bpm.engine.impl.identity.db.DbUserQueryImpl;
import org.cibseven.bpm.engine.impl.interceptor.Session;
import org.cibseven.bpm.engine.impl.interceptor.SessionFactory;
import org.cibseven.bpm.engine.impl.persistence.entity.GroupEntity;
import org.cibseven.bpm.engine.impl.persistence.entity.UserEntity;
import org.cibseven.bpm.engine.spring.SpringProcessEnginePlugin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * {@code IdentityProviderPlugin} je Camunda plugin, ktorý integruje
 * autentifikáciu používateľov pomocou OIDC (napr. Keycloak) s interným
 * Camunda identity systémom.
 * <p>
 * Zodpovednosti:
 * <ul>
 *   <li>Vyhľadáva používateľa v Spring Security kontexte (OIDC) ak nie je v databáze</li>
 *   <li>Na základe OIDC tokenu vytvára používateľa a skupiny za behu</li>
 *   <li>Filtrovaním zabezpečuje, že do Camundy sa dostanú len tie skupiny, ktoré už existujú</li>
 * </ul>
 * Tento plugin umožňuje používať Keycloak login pre Camunda webové UI a REST API,
 * pričom zabezpečuje korektné priradenie identít bez potreby ich ručného importovania do DB.
 */
@Configuration
public class IdentityProviderPlugin extends SpringProcessEnginePlugin {

    private static final Logger logger = LoggerFactory.getLogger(IdentityProviderPlugin.class);

    @Value("${oauth2.groupNameAttribute:groups}")
    private String groupNameAttribute;

    @Override
    public void preInit(ProcessEngineConfigurationImpl processEngineConfiguration) {
        processEngineConfiguration.setIdentityProviderSessionFactory(new SessionFactory() {
            @Override
            public Class<?> getSessionType() {
                return WritableIdentityProvider.class;
            }

            @Override
            public Session openSession() {
                return new DbIdentityServiceProvider() {

                    @Override
                    public List<User> findUserByQueryCriteria(DbUserQueryImpl query) {
                        List<User> users = super.findUserByQueryCriteria(query);
                        if (!users.isEmpty()) {
                            return users;
                        }

                        String userId = query.getId();
                        if (userId == null) {
                            logger.debug("No userId in query, fallback to empty result.");
                            return Collections.emptyList();
                        }

                        OidcUser oidcUser = getOidcUser();
                        if (oidcUser == null) {
                            logger.debug("No valid OIDC user found in SecurityContext for userId: {}", userId);
                            return Collections.emptyList();
                        }

                        return List.of(createUserFromOidc(oidcUser));
                    }

                    @Override
                    public List<Group> findGroupByQueryCriteria(DbGroupQueryImpl query) {
                        String userId = query.getUserId();
                        if (userId == null) {
                            return super.findGroupByQueryCriteria(query);
                        }

                        OidcUser oidcUser = getOidcUser();
                        if (oidcUser == null) {
                            logger.debug("Fallback to DB for userId: {}", userId);
                            return super.findGroupByQueryCriteria(query);
                        }
                        Set<String> knownGroupIds = getKnownGroupIds();
                        List<String> userGroups = oidcUser.getAttribute(groupNameAttribute);
                        System.out.println("OIDC '" + groupNameAttribute + "' for user " + userId + " -> " + userGroups);
                        System.out.println("Known group IDs -> " + knownGroupIds);

                        if (userGroups == null || userGroups.isEmpty()) {
                            logger.debug("OIDC user has no '{}' attribute or it's empty, userId: {}", groupNameAttribute, userId);
                            return super.findGroupByQueryCriteria(query);
                        }


                        if (userGroups == null) {
                            userGroups = Collections.emptyList();
                        }
                        List<Group> mappedGroups = userGroups.stream()
                                .filter(knownGroupIds::contains)
                                .map(this::toGroupEntity)
                                .collect(Collectors.toList());

                        if (mappedGroups.isEmpty()) {
                            logger.debug("OIDC user groups do not match any known Camunda groups, userId: {}", userId);
                        }else {
                            logger.debug("OIDC user groups  match some '{}' known Camunda groups, userId: {}",mappedGroups, userId);
                        }

                        return mappedGroups;
                    }

                    private OidcUser getOidcUser() {
                        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                        if (auth != null && auth.getPrincipal() instanceof OidcUser oidcUser) {
                            return oidcUser;
                        }
                        return null;
                    }

                    private UserEntity createUserFromOidc(OidcUser oidcUser) {
                        UserEntity userEntity = new UserEntity();
                        userEntity.setId(oidcUser.getEmail());
                        userEntity.setFirstName(oidcUser.getGivenName());
                        userEntity.setLastName(oidcUser.getFamilyName());
                        userEntity.setEmail(oidcUser.getEmail());
                        return userEntity;
                    }

                    @SuppressWarnings("unchecked")
                    private Set<String> getKnownGroupIds() {
                        List<GroupEntity> existingGroups = getDbEntityManager()
                                .selectList("selectGroupByQueryCriteria", new DbGroupQueryImpl());

                        return existingGroups.stream()
                                .map(Group::getId)
                                .collect(Collectors.toUnmodifiableSet());
                    }

                    private GroupEntity toGroupEntity(String groupId) {
                        GroupEntity group = new GroupEntity();
                        group.setId(groupId);
                        group.setName(groupId);
                        group.setType("OIDC");
                        return group;
                    }
                };
            }
        });
    }
}