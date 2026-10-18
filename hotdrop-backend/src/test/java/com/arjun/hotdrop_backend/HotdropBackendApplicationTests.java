package com.arjun.hotdrop_backend;

import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@TestPropertySource(properties = {
		"spring.data.redis.url=redis://localhost:6379"
})
class HotdropBackendApplicationTests {

	@MockitoBean
	private LettuceBasedProxyManager<byte[]> proxyManager;

	@Test
	void contextLoads() {
	}

}
