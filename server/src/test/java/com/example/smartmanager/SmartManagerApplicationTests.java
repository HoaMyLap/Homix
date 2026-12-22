package com.example.smartmanager;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
        "app.workers.enabled=false"
})
class SmartManagerApplicationTests {

	@Test
	void contextLoads() {
	}

}
