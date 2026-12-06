package com.picsou.service;

import com.picsou.model.AppUser;
import com.picsou.model.FamilyMember;
import com.picsou.model.UserRole;
import com.picsou.repository.AccountRepository;
import com.picsou.repository.AppUserRepository;
import com.picsou.repository.FamilyMemberRepository;
import com.picsou.repository.GoalRepository;
import com.picsou.repository.SharedResourceRepository;
import com.picsou.repository.SharingSettingsRepository;
import com.picsou.repository.UserMfaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Testes unitários de regressão para as rotinas refatoradas de {@link FamilyService}
 * após pagamento da dívida técnica apontada pelo SonarQube (java:S2119, java:S5850 e java:S8786).
 */
@ExtendWith(MockitoExtension.class)
class FamilyServiceTest {

    @Mock FamilyMemberRepository memberRepository;
    @Mock AppUserRepository userRepository;
    @Mock UserMfaRepository userMfaRepository;
    @Mock SharingSettingsRepository sharingSettingsRepository;
    @Mock SharedResourceRepository sharedResourceRepository;
    @Mock AccountRepository accountRepository;
    @Mock GoalRepository goalRepository;
    @Mock PasswordEncoder passwordEncoder;

    @InjectMocks FamilyService familyService;

    @Test
    void resetPasswordToken_geraTokenHex64DistintoEAtualizaExpiracao() {
        FamilyMember member = FamilyMember.builder().id(1L).displayName("Ana").build();
        AppUser user = AppUser.builder().id(10L).username("ana").member(member).role(UserRole.MEMBER).build();
        when(memberRepository.findById(1L)).thenReturn(Optional.of(member));
        when(userRepository.findByMemberId(1L)).thenReturn(Optional.of(user));

        String token1 = familyService.resetPasswordToken(1L);
        String token2 = familyService.resetPasswordToken(1L);

        assertEquals(64, token1.length());
        assertTrue(token1.matches("[0-9a-f]{64}"));
        assertNotEquals(token1, token2);
        assertEquals(token2, user.getActivationToken());
        assertNotNull(user.getActivationTokenExpires());
        verify(userRepository, times(2)).save(user);
    }

    @Test
    void generateActivationToken_derivaUsernameSemAcentosNemPontosNasExtremidades() {
        FamilyMember member = FamilyMember.builder().id(2L).displayName("...Ána   Céline---").build();
        when(memberRepository.findById(2L)).thenReturn(Optional.of(member));
        when(userRepository.findByMemberId(2L)).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("ana.celine")).thenReturn(false);

        String token = familyService.generateActivationToken(2L);

        assertEquals(64, token.length());
        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).save(captor.capture());
        assertEquals("ana.celine", captor.getValue().getUsername());
        assertEquals(token, captor.getValue().getActivationToken());
    }

    @Test
    void generateActivationToken_nomeSomenteComSimbolosOuPontos_usaFallbackUserETrataColisao() {
        FamilyMember member = FamilyMember.builder().id(3L).displayName("...___!!!...").build();
        when(memberRepository.findById(3L)).thenReturn(Optional.of(member));
        when(userRepository.findByMemberId(3L)).thenReturn(Optional.empty());
        when(userRepository.existsByUsername("user")).thenReturn(true);
        when(userRepository.existsByUsername("user.2")).thenReturn(false);

        familyService.generateActivationToken(3L);

        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).save(captor.capture());
        assertEquals("user.2", captor.getValue().getUsername());
    }
}
