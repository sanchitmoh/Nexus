package com.nexus.stream.logs;

import java.io.Serializable;
import java.util.List;

public interface PatternLibraryLoader extends Serializable {

    List<LogPattern> load();
}
