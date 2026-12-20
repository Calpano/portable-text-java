package com.calpano.portabletext.xml;

import org.junit.jupiter.api.Test;

import static com.google.common.truth.Truth.assertThat;

class XmlUrisTest {

    /** The examples of RFC 3986, section 5.4. */
    @Test
    void asRfc3986HasIt() {
        String base = "http://a/b/c/d;p?q";
        String[][] examples = {
                {"g:h", "g:h"}, {"g", "http://a/b/c/g"}, {"./g", "http://a/b/c/g"}, {"g/", "http://a/b/c/g/"},
                {"/g", "http://a/g"}, {"//g", "http://g"}, {"?y", "http://a/b/c/d;p?y"}, {"g?y", "http://a/b/c/g?y"},
                {"#s", "http://a/b/c/d;p?q#s"}, {"g#s", "http://a/b/c/g#s"}, {"g?y#s", "http://a/b/c/g?y#s"},
                {";x", "http://a/b/c/;x"}, {"g;x", "http://a/b/c/g;x"}, {"g;x?y#s", "http://a/b/c/g;x?y#s"},
                {"", "http://a/b/c/d;p?q"}, {".", "http://a/b/c/"}, {"./", "http://a/b/c/"}, {"..", "http://a/b/"},
                {"../", "http://a/b/"}, {"../g", "http://a/b/g"}, {"../..", "http://a/"}, {"../../", "http://a/"},
                {"../../g", "http://a/g"},
                {"../../../g", "http://a/g"}, {"../../../../g", "http://a/g"}, {"/./g", "http://a/g"},
                {"/../g", "http://a/g"}, {"g.", "http://a/b/c/g."}, {".g", "http://a/b/c/.g"}, {"g..", "http://a/b/c/g.."},
                {"..g", "http://a/b/c/..g"}, {"./../g", "http://a/b/g"}, {"./g/.", "http://a/b/c/g/"},
                {"g/./h", "http://a/b/c/g/h"}, {"g/../h", "http://a/b/c/h"}, {"g;x=1/./y", "http://a/b/c/g;x=1/y"},
                {"g;x=1/../y", "http://a/b/c/y"}, {"g?y/./x", "http://a/b/c/g?y/./x"}, {"g?y/../x", "http://a/b/c/g?y/../x"},
                {"g#s/./x", "http://a/b/c/g#s/./x"}, {"g#s/../x", "http://a/b/c/g#s/../x"}, {"http:g", "http:g"}};
        for (String[] e : examples) assertThat(XmlUris.resolve(base, e[0])).isEqualTo(e[1]);
    }

    @Test
    void againstARelativeBaseTheResultIsRelative() {
        assertThat(XmlUris.resolve("art/b.svg", "c.png")).isEqualTo("art/c.png");
        assertThat(XmlUris.resolve("art/b.svg", "../c.png")).isEqualTo("c.png");
        assertThat(XmlUris.resolve("b.svg", "../c.png")).isEqualTo("../c.png");
        assertThat(XmlUris.resolve("../x/", "../../c.png")).isEqualTo("../../c.png");
    }
}
