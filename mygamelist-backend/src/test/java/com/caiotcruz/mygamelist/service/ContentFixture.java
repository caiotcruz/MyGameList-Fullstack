package com.caiotcruz.mygamelist.service;

import static org.mockito.Mockito.*;
import static org.mockito.AdditionalAnswers.returnsFirstArg;

final class ContentFixture {
    static ContentPolicy open() {
        var policy=mock(ContentPolicy.class);
        when(policy.catalog(anyList())).thenAnswer(returnsFirstArg());
        when(policy.visible(anyList(),any())).thenAnswer(returnsFirstArg());
        return policy;
    }
}
