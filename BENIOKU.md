# Pastel Satranç

Pastel Blok, Pastel Sudoku ile aynı 7 temayı kullanan satranç oyunu. Android 13 ve üzeri.

## Modlar
- **Bilgisayara karşı:** Kolay, Orta, Zor, Uzman. Renk seçilebilir (Beyaz, Siyah, Rastgele).
- **İki kişi:** Aynı telefonda sırayla. "Çevir" tahtayı döndürür.
- **Online:** Oda kur (4 haneli kodu arkadaşına söyle), koda katıl ya da rastgele rakip bul.
  Beraberlik teklifi, pes etme ve rövanş var. Rakip 90 saniyeden uzun süre bağlantısız kalırsa ya da oyundan çıkarsa oyunu kazanırsın.
  Uygulama kapanırsa açıldığında oyuna geri bağlanır.

## Kurallar
Rok, geçerken alma, terfi (taş seçimli), şah-mat, pat, üç kez tekrar, 50 hamle kuralı ve yetersiz taş beraberliği.

## Yıldızlar ve temalar
- Bilgisayarı yenmek: Kolay +1, Orta +2, Zor +3, Uzman +5. Zor ya da Uzman'a karşı beraberlik +1.
- Online galibiyet +3, beraberlik +1.
- Temalar: Pastel ve Gece ücretsiz; Okyanus 3, Gün Batımı 6, Orman 10, Şeker 15, Neon 20 yıldız.

## Online sunucu
Firebase Realtime Database (`Config.kt`). Veritabanı kuralları yalnızca `satranc` ve `tavla` bölümlerine izin verir.

## Dosyalar
- `Chess.kt` – kurallar ve hamle üretimi
- `Engine.kt` – bilgisayar rakip (alfa-beta arama)
- `ChessGame.kt` – oyun durumu, geri alma, kayıt
- `Net.kt` – Firebase bağlantısı, oda ve eşleşme
- `OnlineChess.kt` – online hamle eşitlemesi
- `ChessView.kt` – menüler, tahta, paneller
- `Pieces.kt` – taş çizimleri
- `Palette.kt`, `Profile.kt`, `Sounds.kt`
