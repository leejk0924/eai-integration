package com.eai.integration.application.port.out;

import com.eai.integration.domain.NewOrder;
import java.util.List;

public interface OrderRepository {

    void saveAll(List<NewOrder> orders);
}
