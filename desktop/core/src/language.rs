use serde::{Deserialize, Serialize};
use std::fmt;

/// A code such as `en` or `zh-TW`.
#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(try_from = "String", into = "String")]
pub struct LanguageCode(String);

impl LanguageCode {
    pub fn parse(raw: &str) -> Option<Self> {
        let raw = raw.trim();
        let (base, region) = match raw.split_once('-') {
            Some((base, region)) => (base, Some(region)),
            None => (raw, None),
        };
        let base_ok = (2..=3).contains(&base.len()) && base.bytes().all(|b| b.is_ascii_lowercase());
        let region_ok = region.is_none_or(|r| {
            (2..=4).contains(&r.len()) && r.as_bytes()[0].is_ascii_uppercase() && r.bytes().all(|b| b.is_ascii_alphabetic())
        });
        (base_ok && region_ok).then(|| Self(raw.to_string()))
    }

    pub fn as_str(&self) -> &str {
        &self.0
    }

    pub fn base(&self) -> &str {
        self.0.split('-').next().unwrap_or(&self.0)
    }
}

impl TryFrom<String> for LanguageCode {
    type Error = String;
    fn try_from(value: String) -> Result<Self, String> {
        Self::parse(&value).ok_or_else(|| format!("Not a language code: {value}"))
    }
}

impl From<LanguageCode> for String {
    fn from(value: LanguageCode) -> Self {
        value.0
    }
}

impl fmt::Display for LanguageCode {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.0)
    }
}

macro_rules! variants {
    ($($name:ident, $code:literal, $label:literal;)*) => {
        /// A regional spelling the user prefers. The order here is the order in prompts.
        #[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
        pub enum LanguageVariant { $(#[serde(rename = $code)] $name),* }

        impl LanguageVariant {
            pub const ALL: &'static [Self] = &[$(Self::$name),*];
            pub fn code(self) -> &'static str { match self { $(Self::$name => $code),* } }
            pub fn label(self) -> &'static str { match self { $(Self::$name => $label),* } }
            pub fn base(self) -> &'static str { self.code().split('-').next().unwrap_or("") }
        }
    };
}

variants! {
    EnUs, "en-US", "US English";
    EnGb, "en-GB", "UK English";
    EnAu, "en-AU", "Australian English";
    EnCa, "en-CA", "Canadian English";
    ZhCn, "zh-CN", "Simplified Chinese (Mainland China)";
    ZhHk, "zh-HK", "Traditional Chinese (Hong Kong)";
    ZhTw, "zh-TW", "Traditional Chinese (Taiwan)";
    EsMx, "es-MX", "Mexican Spanish";
    EsEs, "es-ES", "Spanish (Spain)";
    EsUs, "es-US", "Spanish (United States)";
    FrFr, "fr-FR", "French (France)";
    FrCa, "fr-CA", "Canadian French";
    PtPt, "pt-PT", "European Portuguese";
    PtBr, "pt-BR", "Brazilian Portuguese";
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_codes_and_rejects_the_rest() {
        for good in ["en", " ko ", "fil", "zh-TW", "zh-Hant"] {
            assert!(LanguageCode::parse(good).is_some(), "{good}");
        }
        for bad in ["", "e", "EN", "en-us", "en-U", "english", "en-USAXX"] {
            assert!(LanguageCode::parse(bad).is_none(), "{bad}");
        }
        assert_eq!(LanguageCode::parse("zh-TW").unwrap().base(), "zh");
    }
}
