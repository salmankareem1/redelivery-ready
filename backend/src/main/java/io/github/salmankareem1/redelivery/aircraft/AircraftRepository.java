package io.github.salmankareem1.redelivery.aircraft;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AircraftRepository extends JpaRepository<Aircraft, Long> {

    List<Aircraft> findAllByOrderByScheduledRedeliveryDateAsc();
}
