package vn.edu.hcmut.tmc.qr.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

interface SigningKeyRepository extends JpaRepository<SigningKeyEntity, Integer> {
}
