package com.eai.integration.application.port.out;

import com.eai.integration.domain.ParsedOrderFile;
import java.nio.file.Path;

public interface OrderFileParser {

    ParsedOrderFile parse(Path file);
}
