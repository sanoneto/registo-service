package com.aneto.registo_horas_service.nutrition.diary;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface PlusAccounts extends JpaRepository<PlusAccount,UUID> {}
